package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.*
import com.flossypickle.poweroutagemonitor.monitoring.PowerSnapshot
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import org.junit.Assert.*
import org.junit.Test

class ScheduledAlertMessageFactoryTest {
    @Test fun scheduledIdsUseDueTimeAndOutageUpdatesShareIncidentOrdering() {
        val settings = MonitorStore.Settings(true, true, 30_000, 30_000, true, "Sample monitor")
        val state = OutageEngine.State(
            phase = OutageEngine.Phase.OUTAGE,
            outageStartedEpochMs = 1_000,
            confirmedAtEpochMs = 2_000
        )
        val snapshot = PowerSnapshot(0, 90, 3, null)
        val heartbeat = ScheduledAlertMessageFactory.create(
            ScheduledAlertPolicy.Notice.Heartbeat(50_000), settings, state, snapshot,
            true, 70_000, emptyList()
        )
        val update = ScheduledAlertMessageFactory.create(
            ScheduledAlertPolicy.Notice.OutageUpdate(1_000, 60_000), settings, state, snapshot,
            true, 70_000, emptyList()
        )

        assertEquals("heartbeat-50000", heartbeat.eventId)
        assertEquals("outage-update-1000-60000", update.eventId)
        assertEquals("power-event-1000", update.orderingKey)
        assertEquals("Sample monitor: el monitor funciona", heartbeat.title)
        assertEquals("Corte confirmado. Batería del monitor: 90%.\nÚltimas 24 h: 1 corte, 1 min sin luz.", heartbeat.body)
        assertEquals("Van 1 min 9 s. Batería del monitor: 90%.\nÚltimas 24 h: 1 corte, 1 min sin luz.", update.body)
    }

    @Test fun sourceWarningDescribesUnknownGridStatusRatherThanGridLoss() {
        val message = ScheduledAlertMessageFactory.create(ScheduledAlertPolicy.Notice.SourceUnavailable(1000),
            MonitorStore.Settings(true, true, 30_000, 30_000, true, "Sample monitor"), OutageEngine.State(OutageEngine.Phase.POWERED), PowerSnapshot(0, 90, 3, null),
            false, 400_000, emptyList())
        assertEquals("Sample monitor: no sé si hay luz", message.title)
        assertTrue(message.body.endsWith("Esto no confirma un corte."))
    }
    @Test fun readableAgainSaysHowLongTheReadingWasMissing() {
        val message = ScheduledAlertMessageFactory.create(ScheduledAlertPolicy.Notice.SourceAvailableAgain(1000),
            MonitorStore.Settings(true, true, 30_000, 30_000, true, "Sample monitor"), OutageEngine.State(OutageEngine.Phase.POWERED), PowerSnapshot(1, 90, 2, null),
            true, 400_000, emptyList())
        assertEquals("Sample monitor: el monitor volvió a leer", message.title)
        assertEquals("Hay luz. Estuvo 6 min 39 s sin dato.", message.body)
    }
}
