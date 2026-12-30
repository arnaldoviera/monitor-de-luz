package com.flossypickle.poweroutagemonitor.integrations.healthcheck

import com.flossypickle.poweroutagemonitor.integrations.internet.NetworkProbe
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.flossypickle.poweroutagemonitor.integrations.runAwake
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Sends the periodic life signal. It is driven only by the foreground monitoring service, so a
 * received ping proves that monitoring itself is running, not merely that the phone is on.
 */
internal class HealthcheckPinger(
    context: Context,
    private val openConnection: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    private val context = context.applicationContext
    private val store = HealthcheckStore(context)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val pendingIntent by lazy {
        PendingIntent.getBroadcast(
            this.context,
            REQUEST_CODE,
            Intent(this.context, HealthcheckReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Safe to call on every service event: sends only when due and re-arms the next alarm. */
    fun tick(nowEpochMs: Long = System.currentTimeMillis()) {
        val url = store.url()
        if (url == null || !MonitorStore(context).settings().monitoringEnabled) {
            cancel()
            return
        }
        if (HealthcheckPolicy.nextPingAt(store.lastAttemptEpochMs(), nowEpochMs) <= nowEpochMs) {
            store.recordAttempt(nowEpochMs)
            sendInBackground(url)
        }
        schedule(HealthcheckPolicy.nextPingAt(store.lastAttemptEpochMs(), nowEpochMs))
    }

    fun cancel() = alarmManager.cancel(pendingIntent)

    private fun schedule(atEpochMs: Long) {
        alarmManager.cancel(pendingIntent)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pendingIntent)
                return
            } catch (_: SecurityException) { /* Access may have been revoked since the check. */ }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pendingIntent)
    }

    private fun sendInBackground(url: String) = runAwake(context, "healthcheck-ping", AWAKE_MS) {
        var error: String? = null
        for (attempt in 1..ATTEMPTS) {
            error = ping(url, openConnection)
            if (error == null) break
            if (attempt < ATTEMPTS) Thread.sleep(RETRY_DELAY_MS)
        }
        if (error == NO_CONNECTION) {
            // Wifi connected but without internet: one more try through the SIM.
            error = NetworkProbe.overMobile(context) { network ->
                ping(url) { network.openConnection(it) as HttpsURLConnection }
            } ?: error
        }
        // The address may have been changed or removed while this request was running.
        if (store.url() == url) store.recordResult(error, System.currentTimeMillis())
    }

    /** Returns null on success, otherwise a short reason. The body never contains names or places. */
    private fun ping(url: String, open: (URL) -> HttpsURLConnection): String? {
        var connection: HttpsURLConnection? = null
        return try {
            val monitor = MonitorStore(context)
            val battery = monitor.lastSnapshot()?.batteryPercent?.toString() ?: "?"
            val body = "estado=${monitor.state().phase.name} bateria=$battery%".toByteArray(Charsets.UTF_8)
            connection = open(URL(url)).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                setFixedLengthStreamingMode(body.size)
            }
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            // Healthchecks.io answers 200 "OK (not found)" when the UUID does not exist.
            val answer = if (status == 200) {
                connection.inputStream.bufferedReader().use { it.readText() }.trim()
            } else ""
            when {
                status == 200 && answer.equals("OK", ignoreCase = true) -> null
                status == 200 -> "Healthchecks.io respondió: ${answer.take(60)}"
                else -> "Healthchecks.io respondió HTTP $status"
            }
        } catch (_: IOException) {
            NO_CONNECTION
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val REQUEST_CODE = 4123
        const val ATTEMPTS = 3
        const val TIMEOUT_MS = 10_000
        const val RETRY_DELAY_MS = 5_000L
        const val AWAKE_MS = 150_000L
        const val NO_CONNECTION = "Sin conexión con Healthchecks.io"
    }
}
