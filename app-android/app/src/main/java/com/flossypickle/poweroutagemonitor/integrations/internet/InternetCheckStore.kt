package com.flossypickle.poweroutagemonitor.integrations.internet

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Link
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Phase
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result

/** Device-protected so the checks resume after a reboot, even before the first unlock. */
internal class InternetCheckStore(context: Context) {
    enum class Kind(val key: String) { WIFI("wifi"), SIM("sim") }

    private val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        context.createDeviceProtectedStorageContext()
    } else context.applicationContext
    private val prefs = storage.getSharedPreferences("internet_check", Context.MODE_PRIVATE)

    fun enabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)
    fun shortTimes(): Boolean = prefs.getBoolean(KEY_SHORT_TIMES, false)

    /** Turning the feature on or off, or changing its times, starts from a clean state. */
    fun saveSettings(enabled: Boolean, shortTimes: Boolean) {
        check(prefs.edit().clear().putBoolean(KEY_ENABLED, enabled).putBoolean(KEY_SHORT_TIMES, shortTimes).commit()) {
            "Unable to save the internet check settings"
        }
    }

    fun stableSinceEpochMs(): Long? = prefs.long(KEY_STABLE_SINCE)

    fun saveStableSince(epochMs: Long?) {
        if (epochMs == stableSinceEpochMs()) return
        val editor = prefs.edit()
        if (epochMs == null) editor.remove(KEY_STABLE_SINCE) else editor.putLong(KEY_STABLE_SINCE, epochMs)
        editor.commit()
    }

    fun link(kind: Kind): Link = Link(
        phase = runCatching { Phase.valueOf(prefs.getString(kind.key + PHASE, null).orEmpty()) }
            .getOrDefault(Phase.HEALTHY),
        failures = prefs.getInt(kind.key + FAILURES, 0),
        lastProbeAtEpochMs = prefs.long(kind.key + LAST_PROBE),
        lastResult = prefs.getString(kind.key + LAST_RESULT, null)
            ?.let { runCatching { Result.valueOf(it) }.getOrNull() },
        downSinceEpochMs = prefs.long(kind.key + DOWN_SINCE),
        probeStartedAtEpochMs = prefs.long(kind.key + PROBE_STARTED)
    )

    fun saveLink(kind: Kind, link: Link) {
        if (link == link(kind)) return
        val editor = prefs.edit()
            .putString(kind.key + PHASE, link.phase.name)
            .putInt(kind.key + FAILURES, link.failures)
        editor.long(kind.key + LAST_PROBE, link.lastProbeAtEpochMs)
        editor.long(kind.key + DOWN_SINCE, link.downSinceEpochMs)
        editor.long(kind.key + PROBE_STARTED, link.probeStartedAtEpochMs)
        if (link.lastResult == null) editor.remove(kind.key + LAST_RESULT)
        else editor.putString(kind.key + LAST_RESULT, link.lastResult.name)
        editor.commit()
    }

    /** Times of the confirmed home-internet outages, to count the ones of the last day. */
    fun wifiDowns(): List<Long> = prefs.getString(KEY_WIFI_DOWNS, null).orEmpty()
        .split(',').mapNotNull { it.toLongOrNull() }

    fun saveWifiDowns(downsEpochMs: List<Long>) {
        prefs.edit().putString(KEY_WIFI_DOWNS, downsEpochMs.joinToString(",")).commit()
    }

    /** The "probar ahora" button only shows what it saw; it never changes the cycle. */
    fun manualResult(kind: Kind): Result? = prefs.getString(kind.key + MANUAL_RESULT, null)
        ?.let { runCatching { Result.valueOf(it) }.getOrNull() }

    fun manualAtEpochMs(): Long? = prefs.long(KEY_MANUAL_AT)

    /** A start time and not a flag, so a test cut short by Android does not look endless. */
    fun manualRunning(nowEpochMs: Long): Boolean =
        prefs.long(KEY_MANUAL_STARTED)?.let { nowEpochMs - it in 0 until MANUAL_LIMIT_MS } == true

    fun startManual(nowEpochMs: Long) {
        prefs.edit().putLong(KEY_MANUAL_STARTED, nowEpochMs).commit()
    }

    fun saveManual(wifi: Result, sim: Result, nowEpochMs: Long) {
        prefs.edit()
            .putString(Kind.WIFI.key + MANUAL_RESULT, wifi.name)
            .putString(Kind.SIM.key + MANUAL_RESULT, sim.name)
            .putLong(KEY_MANUAL_AT, nowEpochMs)
            .remove(KEY_MANUAL_STARTED)
            .commit()
    }

    private fun SharedPreferences.long(key: String): Long? = if (contains(key)) getLong(key, 0) else null

    private fun SharedPreferences.Editor.long(key: String, value: Long?) {
        if (value == null) remove(key) else putLong(key, value)
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_SHORT_TIMES = "short_times"
        const val KEY_STABLE_SINCE = "stable_since"
        const val KEY_WIFI_DOWNS = "wifi_downs"
        const val KEY_MANUAL_AT = "manual_at"
        const val KEY_MANUAL_STARTED = "manual_started"
        const val MANUAL_LIMIT_MS = 2 * 60_000L
        const val PHASE = "_phase"
        const val FAILURES = "_failures"
        const val LAST_PROBE = "_last_probe"
        const val LAST_RESULT = "_last_result"
        const val DOWN_SINCE = "_down_since"
        const val PROBE_STARTED = "_probe_started"
        const val MANUAL_RESULT = "_manual_result"
    }
}
