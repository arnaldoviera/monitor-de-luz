package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.BatteryLowAlertPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryLowAlertPolicyTest {
    private val outage = OutageEngine.State(
        phase = OutageEngine.Phase.OUTAGE,
        phaseSinceEpochMs = 70_000L,
        outageStartedEpochMs = 10_000L,
        confirmedAtEpochMs = 70_000L
    )

    @Test fun `a full discharge sends exactly one warning at each level`() {
        var alerted: Int? = null
        val sent = mutableListOf<Pair<Int, Int>>()
        for (battery in 100 downTo 1) {
            level(outage, false, battery, alertedOutage = alerted?.let { 10_000L }, alertedLevel = alerted)?.let {
                sent += battery to it
                alerted = it
            }
        }
        assertEquals(listOf(30 to 30, 20 to 20, 10 to 10, 5 to 5), sent)
    }

    @Test fun `skipped levels produce only the lowest one reached`() {
        assertEquals(10, level(outage, false, 8))
        assertEquals(10, level(outage, false, 8, alertedOutage = 10_000L, alertedLevel = 30))
    }

    @Test fun `a battery that rises slightly does not repeat a level`() {
        assertNull(level(outage, false, 21, alertedOutage = 10_000L, alertedLevel = 20))
        assertNull(level(outage, false, 20, alertedOutage = 10_000L, alertedLevel = 20))
    }

    @Test fun `a new outage starts again and an upgraded marker without level warns`() {
        assertEquals(20, level(outage.copy(outageStartedEpochMs = 200_000L), false, 15,
            alertedOutage = 10_000L, alertedLevel = 10))
        assertEquals(20, level(outage, false, 15, alertedOutage = 10_000L, alertedLevel = null))
    }

    @Test fun `silent above first level, with unknown battery, power back, unconfirmed or disabled`() {
        assertNull(level(outage, false, 31))
        assertNull(level(outage, false, null))
        assertNull(level(outage, true, 20))
        assertNull(level(outage, null, 20))
        assertNull(level(outage.copy(phase = OutageEngine.Phase.PENDING_OUTAGE), false, 20))
        assertNull(level(outage, false, 20, enabled = false))
    }

    @Test fun `custom first level keeps the lower fixed levels`() {
        assertEquals(listOf(25, 20, 10, 5), BatteryLowAlertPolicy.levels(25))
        assertEquals(listOf(10, 5), BatteryLowAlertPolicy.levels(10))
        assertEquals(listOf(50, 30, 20, 10, 5), BatteryLowAlertPolicy.levels(50))
    }

    private fun level(
        state: OutageEngine.State,
        powered: Boolean?,
        battery: Int?,
        enabled: Boolean = true,
        alertedOutage: Long? = null,
        alertedLevel: Int? = null
    ) = BatteryLowAlertPolicy.levelToSend(
        state = state,
        externallyPowered = powered,
        batteryPercent = battery,
        enabled = enabled,
        firstLevel = 30,
        alertedOutageStartedEpochMs = alertedOutage,
        alertedLevel = alertedLevel
    )
}
