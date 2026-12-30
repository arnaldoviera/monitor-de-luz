package com.flossypickle.poweroutagemonitor.integrations.internet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Asks Android for one specific network (wifi or the SIM) and works through it, whatever the
 * phone is using by default. The request is always released, or the radio would stay awake.
 */
internal class NetworkProbe(context: Context) {
    enum class Transport { WIFI, MOBILE }

    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    @Volatile private var refused = false

    /** Runs [block] on the requested network. Null means the network could not be obtained. */
    fun <T> withNetwork(transport: Transport, block: (Network) -> T): T? {
        val request = NetworkRequest.Builder()
            .addTransportType(
                if (transport == Transport.WIFI) NetworkCapabilities.TRANSPORT_WIFI
                else NetworkCapabilities.TRANSPORT_CELLULAR
            )
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val found = AtomicReference<Network?>(null)
        val ready = CountDownLatch(1)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                found.compareAndSet(null, network)
                ready.countDown()
            }
        }
        try {
            connectivity.requestNetwork(request, callback)
        } catch (_: RuntimeException) {
            // Permission refused on some Android 6 builds, or too many requests.
            refused = true
            return null
        }
        return try {
            val waitMs = if (transport == Transport.WIFI) WIFI_WAIT_MS else MOBILE_WAIT_MS
            if (!ready.await(waitMs, TimeUnit.MILLISECONDS)) return null
            found.get()?.let(block)
        } finally {
            runCatching { connectivity.unregisterNetworkCallback(callback) }
        }
    }

    /** True when the phone is already sending everything through the SIM. */
    fun defaultIsMobile(): Boolean = runCatching {
        connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }.getOrDefault(false)

    /**
     * Home internet, seen through the wifi the phone is connected to. Both probes return null
     * when Android refused the request itself, which says nothing about the line.
     */
    fun wifi(): Result? = attempt(Transport.WIFI) { network ->
        val result = ProbeClassifier.wifi(listOf(plain(network), secure(network)))
        // Tells Android the wifi has no internet, so it moves alerts to the SIM sooner.
        if (result != Result.OK) runCatching { connectivity.reportNetworkConnectivity(network, false) }
        result
    }

    /** The SIM's data: the usual web test plus a real greeting from the mail server. */
    fun sim(): Result? = attempt(Transport.MOBILE) { network ->
        ProbeClassifier.sim(plain(network), mailServerReached(network))
    }

    private fun attempt(transport: Transport, block: (Network) -> Result): Result? {
        refused = false
        val result = withNetwork(transport, block)
        return result ?: if (refused) null else Result.NO_NETWORK
    }

    /**
     * Written by hand over a plain socket: Android blocks unencrypted requests made the usual
     * way, and an unencrypted one is the only kind a provider page can answer in the open.
     */
    private fun plain(network: Network): Result {
        var socket: Socket? = null
        return try {
            socket = socket(network, ProbeClassifier.PLAIN_HOST, 80, TIMEOUT_MS)
            socket.soTimeout = TIMEOUT_MS
            socket.getOutputStream().apply {
                write(
                    ("GET ${ProbeClassifier.PLAIN_PATH} HTTP/1.1\r\nHost: ${ProbeClassifier.PLAIN_HOST}\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                )
                flush()
            }
            val statusLine = socket.getInputStream().bufferedReader(Charsets.US_ASCII).readLine()
            ProbeClassifier.plain(ProbeClassifier.statusOf(statusLine))
        } catch (_: IOException) {
            ProbeClassifier.plain(null)
        } catch (_: RuntimeException) {
            ProbeClassifier.plain(null)
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun secure(network: Network): Result {
        var connection: HttpURLConnection? = null
        return try {
            connection = open(network, ProbeClassifier.SECURE_URL)
            val status = connection.responseCode
            val body = if (status == 200) {
                connection.inputStream.bufferedReader().use { it.readText() }.take(MAX_BODY_CHARS)
            } else null
            ProbeClassifier.secure(status, body)
        } catch (_: IOException) {
            // Includes a certificate that is not the site's: a provider page in the way.
            ProbeClassifier.secure(null, null)
        } catch (_: RuntimeException) {
            ProbeClassifier.secure(null, null)
        } finally {
            connection?.disconnect()
        }
    }

    private fun open(network: Network, address: String): HttpURLConnection =
        (network.openConnection(URL(address)) as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Connection", "close")
        }

    private fun mailServerReached(network: Network): Boolean {
        var plainSocket: Socket? = null
        var tlsSocket: SSLSocket? = null
        return try {
            plainSocket = socket(network, MAIL_HOST, MAIL_PORT, TIMEOUT_MS)
            plainSocket.soTimeout = TIMEOUT_MS
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            tlsSocket = factory.createSocket(plainSocket, MAIL_HOST, MAIL_PORT, true) as SSLSocket
            tlsSocket.soTimeout = TIMEOUT_MS
            tlsSocket.startHandshake()
            HttpsURLConnection.getDefaultHostnameVerifier().verify(MAIL_HOST, tlsSocket.session) &&
                tlsSocket.inputStream.bufferedReader(Charsets.US_ASCII).readLine()?.startsWith("220") == true
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        } finally {
            runCatching { tlsSocket?.close() }
            runCatching { plainSocket?.close() }
        }
    }

    companion object {
        /** A socket to [host] that leaves through [network], with the name resolved there too. */
        fun socket(network: Network, host: String, port: Int, connectTimeoutMs: Int): Socket {
            val socket = network.socketFactory.createSocket()
            try {
                socket.connect(InetSocketAddress(network.getByName(host), port), connectTimeoutMs)
            } catch (failure: IOException) {
                runCatching { socket.close() }
                throw failure
            }
            return socket
        }

        /**
         * Second try through the SIM for something that just failed on the usual route. Only
         * while the internet checks are on, and pointless when the phone is already on the SIM.
         */
        fun <T> overMobile(context: Context, block: (Network) -> T): T? {
            if (!InternetCheckStore(context).enabled()) return null
            val probe = NetworkProbe(context)
            if (probe.defaultIsMobile()) return null
            return probe.withNetwork(Transport.MOBILE, block)
        }

        private const val WIFI_WAIT_MS = 8_000L
        private const val MOBILE_WAIT_MS = 30_000L
        private const val TIMEOUT_MS = 10_000
        private const val MAX_BODY_CHARS = 2_000
        private const val MAIL_HOST = "smtp.gmail.com"
        private const val MAIL_PORT = 465
    }
}
