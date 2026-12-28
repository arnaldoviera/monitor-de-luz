package com.flossypickle.poweroutagemonitor.integrations.healthcheck

import android.content.Context
import android.os.Build

/** Device-protected so the signal resumes after a reboot, even before the first unlock. */
internal class HealthcheckStore(context: Context) {
    private val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        context.createDeviceProtectedStorageContext()
    } else context.applicationContext
    private val prefs = storage.getSharedPreferences("healthcheck", Context.MODE_PRIVATE)

    fun url(): String? = prefs.getString(KEY_URL, null)

    /** Null turns the signal off. A new address is due immediately. */
    fun saveUrl(url: String?) {
        require(url == null || HealthcheckPolicy.normalizeUrl(url) == url)
        val editor = prefs.edit().remove(KEY_LAST_ATTEMPT).remove(KEY_LAST_SUCCESS).remove(KEY_LAST_ERROR)
        if (url == null) editor.remove(KEY_URL) else editor.putString(KEY_URL, url)
        check(editor.commit()) { "Unable to save the life-signal address" }
    }

    fun lastAttemptEpochMs(): Long? = prefs.getLong(KEY_LAST_ATTEMPT, 0).takeIf { it > 0 }
    fun lastSuccessEpochMs(): Long? = prefs.getLong(KEY_LAST_SUCCESS, 0).takeIf { it > 0 }
    fun lastError(): String? = prefs.getString(KEY_LAST_ERROR, null)

    fun recordAttempt(nowEpochMs: Long) {
        prefs.edit().putLong(KEY_LAST_ATTEMPT, nowEpochMs).commit()
    }

    fun recordResult(error: String?, nowEpochMs: Long) {
        val editor = prefs.edit()
        if (error == null) editor.putLong(KEY_LAST_SUCCESS, nowEpochMs).remove(KEY_LAST_ERROR)
        else editor.putString(KEY_LAST_ERROR, error)
        editor.commit()
    }

    private companion object {
        const val KEY_URL = "url"
        const val KEY_LAST_ATTEMPT = "last_attempt"
        const val KEY_LAST_SUCCESS = "last_success"
        const val KEY_LAST_ERROR = "last_error"
    }
}
