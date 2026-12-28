package com.flossypickle.poweroutagemonitor.integrations.alerts

import com.flossypickle.poweroutagemonitor.OutageEngine

/** Pure rule for the device-battery warnings: one per level, for each outage. */
internal object BatteryLowAlertPolicy {
    private val FIXED_LEVELS = listOf(30, 20, 10, 5)

    /** The configured first level, followed by every lower fixed level. */
    fun levels(firstLevel: Int): List<Int> =
        listOf(firstLevel) + FIXED_LEVELS.filter { it < firstLevel }

    /**
     * Level to announce now, or null. A battery that skipped levels (for example after a
     * restart) produces only the lowest one reached, never a burst of stale warnings.
     */
    fun levelToSend(
        state: OutageEngine.State,
        externallyPowered: Boolean?,
        batteryPercent: Int?,
        enabled: Boolean,
        firstLevel: Int,
        alertedOutageStartedEpochMs: Long?,
        alertedLevel: Int?
    ): Int? {
        val outageStarted = state.outageStartedEpochMs ?: return null
        if (!enabled || state.phase != OutageEngine.Phase.OUTAGE ||
            externallyPowered != false || batteryPercent == null
        ) return null
        val reached = levels(firstLevel).filter { batteryPercent <= it }.minOrNull() ?: return null
        val previous = alertedLevel.takeIf { alertedOutageStartedEpochMs == outageStarted }
        return reached.takeIf { previous == null || it < previous }
    }
}
