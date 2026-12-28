package com.flossypickle.poweroutagemonitor.integrations.board

import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore

/** Pure rules for copying the outage history to the owner's own Google Sheets board. */
internal object OutageBoardPolicy {
    const val REFRESH_INTERVAL_MS = 15 * 60_000L
    const val RETRY_INTERVAL_MS = 2 * 60_000L
    private const val CHANGE_INTERVAL_MS = 5_000L
    private const val MAX_EVENTS = 100
    private val LINK = Regex(
        "https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]{20,200}/exec\\?k=[A-Za-z0-9_-]{16,100}(?:&v=[A-Za-z0-9_-]{16,100})?"
    )

    data class Event(
        val lostAtEpochMs: Long,
        val restoredAtEpochMs: Long?,
        val brief: Boolean,
        val startBatteryPercent: Int?,
        val endBatteryPercent: Int?
    )

    /** The link carries the write key, so only the complete Apps Script address is accepted. */
    fun normalizeLink(input: String): String? = input.trim().takeIf(LINK::matches)

    fun writeKey(link: String): String = link.substringAfter("?k=").substringBefore("&v=")

    /**
     * Read-only address for people. The write key never leaves the phone.
     * Browsers signed in to several Google accounts get "page not found" on /macros/s/; /a/~/ avoids it.
     */
    fun viewLink(link: String?): String? = link?.takeIf { "&v=" in it }?.let {
        val address = it.substringBefore("?k=").replaceFirst(".com/macros/", ".com/a/~/macros/")
        "$address?v=${it.substringAfter("&v=")}"
    }

    /** The receiver updates rows by power-loss time, so resending the same list is harmless. */
    fun events(history: List<EventHistoryStore.Record>, state: OutageEngine.State): List<Event> {
        val open = state.outageStartedEpochMs?.takeIf {
            state.phase == OutageEngine.Phase.OUTAGE || state.phase == OutageEngine.Phase.PENDING_RESTORE
        }?.let { Event(it, null, false, state.outageStartBatteryPercent, null) }
        return listOfNotNull(open) + history.take(MAX_EVENTS).map {
            Event(
                it.powerLostAtEpochMs, it.restoredAtEpochMs,
                it.kind == EventHistoryStore.KIND_BRIEF_INTERRUPTION,
                it.startingBatteryPercent, it.endingBatteryPercent
            )
        }
    }

    fun isDue(
        fingerprint: Int,
        sentFingerprint: Int?,
        lastSuccessEpochMs: Long?,
        lastAttemptEpochMs: Long?,
        nowEpochMs: Long
    ): Boolean {
        // A failed (or still running) attempt waits longer; after a success, news goes out at once
        // because the board is where the owner checks the current state.
        val lastAttemptFailed = lastAttemptEpochMs != null &&
            (lastSuccessEpochMs == null || lastSuccessEpochMs < lastAttemptEpochMs)
        val wait = if (lastAttemptFailed) RETRY_INTERVAL_MS else CHANGE_INTERVAL_MS
        val sinceAttempt = lastAttemptEpochMs?.let { nowEpochMs - it }
        if (sinceAttempt != null && sinceAttempt in 0 until wait) return false
        if (fingerprint != sentFingerprint || lastSuccessEpochMs == null) return true
        return nowEpochMs - lastSuccessEpochMs !in 0 until REFRESH_INTERVAL_MS
    }
}
