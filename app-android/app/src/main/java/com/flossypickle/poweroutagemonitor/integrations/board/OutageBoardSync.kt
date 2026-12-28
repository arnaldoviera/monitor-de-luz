package com.flossypickle.poweroutagemonitor.integrations.board

import android.content.Context
import com.flossypickle.poweroutagemonitor.integrations.alerts.BatteryLowAlertPolicy
import com.flossypickle.poweroutagemonitor.integrations.runAwake
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Copies recent outages to the owner's Apps Script board; missed copies are repaired later. */
internal class OutageBoardSync(context: Context) {
    private val context = context.applicationContext
    private val store = OutageBoardStore(context)

    fun tick(nowEpochMs: Long = System.currentTimeMillis()) {
        val link = store.link() ?: return
        val monitor = MonitorStore(context)
        val settings = monitor.settings()
        if (!settings.monitoringEnabled) return
        val state = monitor.state()
        val snapshot = monitor.lastSnapshot()
        // Lowest level reached in this outage; reaching a new one refreshes the board.
        val level = BatteryLowAlertPolicy.levelToSend(
            state, snapshot?.externallyPowered, snapshot?.batteryPercent,
            settings.batteryLowAlertEnabled, settings.batteryLowAlertThreshold, null, null
        )
        val events = OutageBoardPolicy.events(EventHistoryStore(context).read(), state)
        val fingerprint = Triple(events, state.phase.name, level).hashCode()
        if (!OutageBoardPolicy.isDue(fingerprint, store.sentFingerprint(), store.lastSuccessEpochMs(),
                store.lastAttemptEpochMs(), nowEpochMs)) return
        store.recordAttempt(nowEpochMs)
        val body = JSONObject().apply {
            put("k", OutageBoardPolicy.writeKey(link))
            put("estado", state.phase.name)
            put("bateria", snapshot?.batteryPercent ?: JSONObject.NULL)
            put("enviado", nowEpochMs)
            put("eventos", JSONArray().apply {
                events.forEach { event ->
                    put(JSONObject().apply {
                        put("corte", event.lostAtEpochMs)
                        put("vuelta", event.restoredAtEpochMs ?: JSONObject.NULL)
                        put("micro", event.brief)
                        put("bateriaInicio", event.startBatteryPercent ?: JSONObject.NULL)
                        put("bateriaFin", event.endBatteryPercent ?: JSONObject.NULL)
                    })
                }
            })
        }.toString()
        runAwake(context, "outage-board") {
            val error = send(link.substringBefore("?k="), body)
            if (store.link() == link) store.recordResult(error, fingerprint, System.currentTimeMillis())
        }
    }

    /** Apps Script runs the POST first and then redirects to a one-use address with its answer. */
    private fun send(address: String, body: String): String? {
        var post: HttpsURLConnection? = null
        var answer: HttpsURLConnection? = null
        return try {
            post = open(address).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            post.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = post.responseCode
            if (status != HttpURLConnection.HTTP_MOVED_TEMP) return "El tablero respondió HTTP $status"
            val next = URL(post.getHeaderField("Location").orEmpty())
            if (next.protocol != "https" || next.host != "script.googleusercontent.com")
                return "El tablero pide iniciar sesión: revisá el acceso de la implementación"
            answer = open(next.toString())
            val text = if (answer.responseCode == 200) {
                answer.inputStream.bufferedReader().use { it.readText() }.trim()
            } else "HTTP ${answer.responseCode}"
            if (text == "OK") null else "El tablero respondió: ${text.take(80)}"
        } catch (_: IOException) {
            "Sin conexión con el tablero"
        } finally {
            post?.disconnect()
            answer?.disconnect()
        }
    }

    private fun open(address: String) = (URL(address).openConnection() as HttpsURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        instanceFollowRedirects = false
    }

    private companion object { const val TIMEOUT_MS = 30_000 }
}
