package com.flossypickle.poweroutagemonitor.integrations.internet

/**
 * Pure rules for watching the home internet (through wifi) and the SIM's mobile data.
 * Nothing here touches Android, so every decision is covered by unit tests.
 */
internal object InternetCheckPolicy {
    const val DAY_MS = 24 * 60 * 60_000L
    /** A probe that has not reported after this long is taken as lost, e.g. the app was closed. */
    const val PROBE_TIMEOUT_MS = 3 * 60_000L
    private const val REBOOT_TOLERANCE_MS = 60_000L
    private const val MAX_ANNOUNCED_DOWNS_PER_DAY = 3

    enum class Result { OK, NO_INTERNET, PORTAL, NO_NETWORK }
    enum class Phase { HEALTHY, SUSPECT, DOWN }
    enum class Announcement { NORMAL, SUMMARY, SILENT }

    data class Rules(
        /** Power must have been steady this long before anything is probed. */
        val stablePowerMs: Long,
        val routineMs: Long,
        val portalRetryMs: Long,
        val otherRetryMs: Long,
        val downRecheckMs: Long,
        val portalFailures: Int,
        val otherFailures: Int,
        /** Wifi is probed again once power settles; the SIM keeps its own slow rhythm. */
        val probeWhenPowerReturns: Boolean
    ) {
        /** Short times for a test at home; the number of failures needed never changes. */
        fun faster(divisor: Long): Rules = copy(
            stablePowerMs = stablePowerMs / divisor,
            routineMs = routineMs / divisor,
            portalRetryMs = portalRetryMs / divisor,
            otherRetryMs = otherRetryMs / divisor,
            downRecheckMs = downRecheckMs / divisor
        )
    }

    val WIFI = Rules(
        stablePowerMs = 10 * 60_000L, routineMs = 30 * 60_000L,
        portalRetryMs = 2 * 60_000L, otherRetryMs = 2 * 60_000L, downRecheckMs = 30 * 60_000L,
        portalFailures = 2, otherFailures = 2, probeWhenPowerReturns = true
    )

    /** No signal can be momentary, so it needs three failures spread over twenty minutes. */
    val SIM = Rules(
        stablePowerMs = 10 * 60_000L, routineMs = 4 * 60 * 60_000L,
        portalRetryMs = 2 * 60_000L, otherRetryMs = 10 * 60_000L, downRecheckMs = 30 * 60_000L,
        portalFailures = 2, otherFailures = 3, probeWhenPowerReturns = false
    )

    data class Link(
        val phase: Phase = Phase.HEALTHY,
        val failures: Int = 0,
        val lastProbeAtEpochMs: Long? = null,
        val lastResult: Result? = null,
        /** First failure of the current episode; kept while SUSPECT or DOWN. */
        val downSinceEpochMs: Long? = null,
        val probeStartedAtEpochMs: Long? = null
    )

    sealed interface Event {
        data class Down(val reason: Result, val sinceEpochMs: Long) : Event
        data class Restored(val downSinceEpochMs: Long, val restoredAtEpochMs: Long) : Event
    }

    data class Outcome(val link: Link, val event: Event?)

    /**
     * Since when power has been steady, or null while it is not. A reboot counts as a fresh
     * start, because networks need time to come back after the phone starts.
     */
    fun stableSince(previousEpochMs: Long?, powered: Boolean, nowEpochMs: Long, bootEpochMs: Long): Long? {
        if (!powered) return null
        val base = previousEpochMs?.takeIf { it <= nowEpochMs } ?: nowEpochMs
        return if (bootEpochMs - base > REBOOT_TOLERANCE_MS) minOf(bootEpochMs, nowEpochMs) else base
    }

    /** A power cut in the middle of a cycle throws the unconfirmed failures away. */
    fun onPowerUnstable(link: Link): Link = when (link.phase) {
        Phase.SUSPECT -> link.copy(phase = Phase.HEALTHY, failures = 0, downSinceEpochMs = null, probeStartedAtEpochMs = null)
        else -> if (link.probeStartedAtEpochMs == null) link else link.copy(probeStartedAtEpochMs = null)
    }

    /** Absolute due time, so asking again on every service event never postpones a probe. */
    fun nextProbeAt(link: Link, rules: Rules, stableSinceEpochMs: Long?, nowEpochMs: Long): Long? {
        if (stableSinceEpochMs == null) return null
        val ready = stableSinceEpochMs + rules.stablePowerMs
        val last = link.lastProbeAtEpochMs?.takeIf { it <= nowEpochMs }
        val due = when (link.phase) {
            Phase.HEALTHY ->
                if (last == null || rules.probeWhenPowerReturns && last < stableSinceEpochMs) ready
                else last + rules.routineMs
            Phase.SUSPECT -> (last ?: nowEpochMs) + retryMs(link.lastResult, rules)
            Phase.DOWN -> (last ?: nowEpochMs) + rules.downRecheckMs
        }
        return maxOf(ready, due)
    }

    fun canStart(link: Link, nowEpochMs: Long): Boolean {
        val started = link.probeStartedAtEpochMs ?: return true
        return nowEpochMs - started !in 0 until PROBE_TIMEOUT_MS
    }

    fun apply(link: Link, rules: Rules, result: Result, nowEpochMs: Long): Outcome {
        if (result == Result.OK) {
            val healthy = Link(lastProbeAtEpochMs = nowEpochMs, lastResult = Result.OK)
            val event = if (link.phase == Phase.DOWN) {
                Event.Restored(link.downSinceEpochMs ?: nowEpochMs, nowEpochMs)
            } else null
            return Outcome(healthy, event)
        }
        val probed = link.copy(lastProbeAtEpochMs = nowEpochMs, lastResult = result, probeStartedAtEpochMs = null)
        if (link.phase == Phase.DOWN) return Outcome(probed, null)
        val failures = link.failures + 1
        val since = link.downSinceEpochMs ?: nowEpochMs
        val needed = if (result == Result.PORTAL) rules.portalFailures else rules.otherFailures
        return if (failures >= needed) {
            Outcome(probed.copy(phase = Phase.DOWN, failures = failures, downSinceEpochMs = since), Event.Down(result, since))
        } else {
            Outcome(probed.copy(phase = Phase.SUSPECT, failures = failures, downSinceEpochMs = since), null)
        }
    }

    /** Downs of the last day, newest included; older ones are forgotten. */
    fun recentDowns(downsEpochMs: List<Long>, nowEpochMs: Long): List<Long> =
        downsEpochMs.filter { nowEpochMs - it in 0 until DAY_MS }

    /** After three announced downs in a day, one summary replaces the stream of mails. */
    fun announceDown(recentDownsIncludingThis: Int): Announcement = when {
        recentDownsIncludingThis <= MAX_ANNOUNCED_DOWNS_PER_DAY -> Announcement.NORMAL
        recentDownsIncludingThis == MAX_ANNOUNCED_DOWNS_PER_DAY + 1 -> Announcement.SUMMARY
        else -> Announcement.SILENT
    }

    fun announceRestored(recentDowns: Int): Boolean = recentDowns <= MAX_ANNOUNCED_DOWNS_PER_DAY

    private fun retryMs(result: Result?, rules: Rules): Long =
        if (result == Result.PORTAL) rules.portalRetryMs else rules.otherRetryMs
}
