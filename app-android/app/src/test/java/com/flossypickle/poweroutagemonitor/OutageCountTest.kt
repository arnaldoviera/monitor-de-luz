package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.OutageCount
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Test

class OutageCountTest {
    private val now = 1_798_381_200_000L

    @Test fun `adds the current outage to the earlier ones`() {
        val history = listOf(outage(120, 100), outage(600, 575))
        assertEquals("Últimas 24 h: 3 cortes con este, 47 min sin luz.",
            OutageCount.lastDay(history, OutageCount.Current(now - 2 * MIN, null), now))
    }

    @Test fun `a restored outage counts until power returned and is not repeated`() {
        val current = OutageCount.Current(now - 90 * MIN, now - 25 * MIN)
        assertEquals("Últimas 24 h: 1 corte, 1 h 5 min sin luz.",
            OutageCount.lastDay(listOf(outage(90, 25)), current, now))
    }

    @Test fun `only the minutes inside the last day count`() {
        val history = listOf(outage(25 * 60, 23 * 60), outage(30 * 60, 24 * 60))
        assertEquals("Últimas 24 h: 1 corte, 1 h sin luz.", OutageCount.lastDay(history, null, now))
        assertEquals("Últimas 24 h: 1 corte, 24 h sin luz.",
            OutageCount.lastDay(history.drop(1), OutageCount.Current(now - 48 * 60 * MIN, null), now))
    }

    @Test fun `brief interruptions do not count`() {
        val brief = outage(10, 9).copy(kind = EventHistoryStore.KIND_BRIEF_INTERRUPTION)
        assertEquals("Últimas 24 h: sin cortes.", OutageCount.lastDay(listOf(brief), null, now))
    }

    @Test fun `without a current outage the count is plain`() {
        assertEquals("Últimas 24 h: 2 cortes, 30 min sin luz.",
            OutageCount.lastDay(listOf(outage(60, 50), outage(300, 280)), null, now))
    }

    private fun outage(lostMinutesAgo: Long, restoredMinutesAgo: Long) = EventHistoryStore.Record(
        kind = EventHistoryStore.KIND_CONFIRMED_OUTAGE,
        powerLostAtEpochMs = now - lostMinutesAgo * MIN,
        confirmedAtEpochMs = null,
        restoredAtEpochMs = now - restoredMinutesAgo * MIN,
        startingBatteryPercent = null,
        endingBatteryPercent = null
    )

    private companion object { const val MIN = 60_000L }
}
