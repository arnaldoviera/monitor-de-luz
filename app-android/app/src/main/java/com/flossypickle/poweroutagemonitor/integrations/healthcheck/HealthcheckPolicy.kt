package com.flossypickle.poweroutagemonitor.integrations.healthcheck

/** Pure rules for the periodic "still alive" ping to Healthchecks.io. */
internal object HealthcheckPolicy {
    const val INTERVAL_MS = 10 * 60_000L
    private val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
    private val ACCEPTED = Regex("(?:https://hc-ping\\.com/)?($UUID_PATTERN)/?", RegexOption.IGNORE_CASE)

    /** Accepts the ping URL or only its UUID; anything else (other hosts, http) is rejected. */
    fun normalizeUrl(input: String): String? = ACCEPTED.matchEntire(input.trim())
        ?.groupValues?.get(1)?.lowercase()?.let { "https://hc-ping.com/$it" }

    /** Absolute due time, so rescheduling on every service event never postpones a ping. */
    fun nextPingAt(lastAttemptEpochMs: Long?, nowEpochMs: Long): Long =
        if (lastAttemptEpochMs == null || lastAttemptEpochMs > nowEpochMs) nowEpochMs
        else maxOf(nowEpochMs, lastAttemptEpochMs + INTERVAL_MS)
}
