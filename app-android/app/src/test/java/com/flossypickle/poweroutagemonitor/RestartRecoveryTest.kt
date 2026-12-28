package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessageFactory
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import org.junit.Assert.assertEquals
import org.junit.Test

/** The saved state plus the first reading after a restart must reveal what changed meanwhile. */
class RestartRecoveryTest {
    private val closedAt = 1_798_381_200_000L
    private val reopenedAt = closedAt + 10 * MIN
    private val settings = MonitorStore.Settings(true, true, MIN, MIN, true, "Casa")

    @Test fun `an outage that began while closed is announced a minute after reopening`() {
        val saved = OutageEngine.State(OutageEngine.Phase.POWERED, closedAt)
        val (kinds, state) = observe(saved, powered = false)
        assertEquals(listOf(AlertKind.OUTAGE), kinds)
        assertEquals(reopenedAt, state.outageStartedEpochMs)
    }

    @Test fun `power that returned while closed is announced a minute after reopening`() {
        val saved = OutageEngine.State(OutageEngine.Phase.OUTAGE, closedAt - MIN, closedAt - 2 * MIN, 80, closedAt - MIN)
        val (kinds, state) = observe(saved, powered = true)
        assertEquals(listOf(AlertKind.RESTORED), kinds)
        assertEquals(OutageEngine.Phase.POWERED, state.phase)
    }

    @Test fun `an outage that began and ended while closed leaves no trace`() {
        val saved = OutageEngine.State(OutageEngine.Phase.POWERED, closedAt)
        assertEquals(emptyList<AlertKind>(), observe(saved, powered = true).first)
    }

    private fun observe(saved: OutageEngine.State, powered: Boolean): Pair<List<AlertKind>, OutageEngine.State> {
        var state = saved
        val kinds = mutableListOf<AlertKind>()
        for (now in listOf(reopenedAt, reopenedAt + MIN)) {
            val next = OutageEngine.update(state, powered, now, 80, MIN, MIN)
            AlertMessageFactory.forTransition(state, next, settings, now) { emptyList() }?.let { kinds += it.kind }
            state = next
        }
        return kinds to state
    }

    private companion object { const val MIN = 60_000L }
}
