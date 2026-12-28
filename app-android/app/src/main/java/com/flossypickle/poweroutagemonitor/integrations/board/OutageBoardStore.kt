package com.flossypickle.poweroutagemonitor.integrations.board

import android.content.Context
import android.os.Build

/** Device-protected, like the history it copies, so syncing resumes before the first unlock. */
internal class OutageBoardStore(context: Context) {
    private val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        context.createDeviceProtectedStorageContext()
    } else context.applicationContext
    private val prefs = storage.getSharedPreferences("outage_board", Context.MODE_PRIVATE)

    fun link(): String? = prefs.getString(KEY_LINK, null)

    fun saveLink(link: String?) {
        require(link == null || OutageBoardPolicy.normalizeLink(link) == link)
        val editor = prefs.edit().clear()
        if (link != null) editor.putString(KEY_LINK, link)
        check(editor.commit()) { "Unable to save the board link" }
    }

    fun sentFingerprint(): Int? = if (prefs.contains(KEY_FINGERPRINT)) prefs.getInt(KEY_FINGERPRINT, 0) else null
    fun lastAttemptEpochMs(): Long? = prefs.getLong(KEY_LAST_ATTEMPT, 0).takeIf { it > 0 }
    fun lastSuccessEpochMs(): Long? = prefs.getLong(KEY_LAST_SUCCESS, 0).takeIf { it > 0 }
    fun lastError(): String? = prefs.getString(KEY_LAST_ERROR, null)

    fun recordAttempt(nowEpochMs: Long) {
        prefs.edit().putLong(KEY_LAST_ATTEMPT, nowEpochMs).commit()
    }

    fun recordResult(error: String?, fingerprint: Int, nowEpochMs: Long) {
        val editor = prefs.edit()
        if (error == null) {
            editor.putInt(KEY_FINGERPRINT, fingerprint).putLong(KEY_LAST_SUCCESS, nowEpochMs).remove(KEY_LAST_ERROR)
        } else editor.putString(KEY_LAST_ERROR, error)
        editor.commit()
    }

    private companion object {
        const val KEY_LINK = "link"
        const val KEY_FINGERPRINT = "fingerprint"
        const val KEY_LAST_ATTEMPT = "last_attempt"
        const val KEY_LAST_SUCCESS = "last_success"
        const val KEY_LAST_ERROR = "last_error"
    }
}
