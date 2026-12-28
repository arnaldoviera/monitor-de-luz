package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessageFactory
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertTime
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertMessageFactoryTest {
    @Test
    fun `confirmed outage creates a stable provider-neutral message`() {
        val before = state(OutageEngine.Phase.PENDING_OUTAGE, confirmedAt = null)
        val after = state(OutageEngine.Phase.OUTAGE, confirmedAt = 70_000L)

        val message = AlertMessageFactory.forTransition(before, after, settings(), 70_000L) { emptyList() }

        assertEquals(AlertKind.OUTAGE, message?.kind)
        assertEquals("power-event-10000", message?.eventId)
        assertTrue(message?.title == "Garage monitor: se cortó la luz")
        assertTrue(message?.body?.endsWith(" h. Batería del monitor: 82%.\nÚltimas 24 h: 1 corte, 1 min sin luz.") == true)
    }

    @Test
    fun `return to outage during restore delay does not duplicate outage alert`() {
        val before = state(OutageEngine.Phase.PENDING_RESTORE, confirmedAt = 70_000L)
        val after = state(OutageEngine.Phase.OUTAGE, confirmedAt = 70_000L)

        assertNull(AlertMessageFactory.forTransition(before, after, settings(), 90_000L) { emptyList() })
    }

    @Test
    fun `stable restoration respects restoration alert setting`() {
        val before = state(OutageEngine.Phase.PENDING_RESTORE, confirmedAt = 70_000L)
        val after = OutageEngine.State(OutageEngine.Phase.POWERED, 190_000L)

        val message = AlertMessageFactory.forTransition(before, after, settings(), 190_000L) { emptyList() }
        assertEquals(AlertKind.RESTORED, message?.kind)
        // Lost at 10 s, stable again from 80 s, confirmed at 190 s: the outage lasted 70 s.
        assertTrue(message?.body?.endsWith("El corte duró 1 min 10 s.\nÚltimas 24 h: 1 corte, 1 min sin luz.") == true)

        val immediate = AlertMessageFactory.forTransition(
            before.copy(phase = OutageEngine.Phase.OUTAGE), after, settings(), 190_000L) { emptyList() }
        assertTrue(immediate?.body?.endsWith("El corte duró 3 min.\nÚltimas 24 h: 1 corte, 3 min sin luz.") == true)

        assertNull(AlertMessageFactory.forTransition(
            before, after, settings().copy(sendRestoreNotification = false), 190_000L
        ) { emptyList() })
    }

    @Test
    fun `duration formatter remains readable for short and long outages`() {
        assertEquals("59 s", AlertMessageFactory.formatDuration(59_999L))
        assertEquals("4 min", AlertMessageFactory.formatDuration(4 * 60_000L))
        assertEquals("2 h 5 min", AlertMessageFactory.formatDuration(125 * 60_000L))
    }

    @Test
    fun `test messages are unmistakable and use independent ids`() {
        val outage = AlertMessageFactory.testOutage(settings(), 10_000L)
        val batteryLow = AlertMessageFactory.testBatteryLow(settings(), 20_000L)
        val restored = AlertMessageFactory.testRestored(settings(), 10_000L, 25_000L)

        assertEquals(AlertKind.TEST, outage.kind)
        assertEquals(AlertKind.TEST, batteryLow.kind)
        assertEquals(AlertKind.TEST, restored.kind)
        assertTrue(outage.title.startsWith("PRUEBA"))
        assertTrue(restored.body.startsWith("Es una prueba"))
        assertTrue(batteryLow.title.contains("queda 30% de batería"))
        assertTrue(batteryLow.body.startsWith("Es una prueba"))
        assertTrue(outage.eventId != restored.eventId)
    }

    @Test
    fun `each battery level is a separate message ordered inside the same outage`() {
        val thirty = AlertMessageFactory.batteryLow(10_000L, 30, 30, settings(), 120_000L, emptyList())
        val twenty = AlertMessageFactory.batteryLow(10_000L, 20, 19, settings(), 240_000L, emptyList())

        assertEquals(AlertKind.BATTERY_LOW, thirty.kind)
        assertEquals("Garage monitor: sigue sin luz, queda 30% de batería", thirty.title)
        assertEquals("Garage monitor: sigue sin luz, queda 19% de batería", twenty.title)
        assertTrue(thirty.eventId != twenty.eventId)
        assertEquals("power-event-10000", thirty.orderingKey)
        assertEquals(thirty.orderingKey, twenty.orderingKey)
        assertTrue(!thirty.body.contains("apagarse"))
    }

    @Test
    fun `last level warns that the phone can shut down`() {
        val message = AlertMessageFactory.batteryLow(10_000L, 5, 5, settings(), 120_000L, emptyList())
        assertTrue(message.body.contains("El monitor puede apagarse"))
    }

    @Test
    fun `message times use the Argentine format`() {
        assertEquals("27/12/2026 11:20", AlertTime.format(1_798_381_200_000L,
            java.util.TimeZone.getTimeZone("America/Argentina/Buenos_Aires")))
    }

    @Test
    fun `short time shows the day only when it is not today`() {
        val zone = java.util.TimeZone.getTimeZone("America/Argentina/Buenos_Aires")
        val now = 1_798_381_200_000L
        assertEquals("11:20 h", AlertTime.short(now, now, zone))
        assertEquals("26/12, 23:20 h", AlertTime.short(now - 12 * 3_600_000L, now, zone))
    }

    private fun state(phase: OutageEngine.Phase, confirmedAt: Long?) = OutageEngine.State(
        phase = phase,
        phaseSinceEpochMs = if (phase == OutageEngine.Phase.PENDING_OUTAGE) 10_000L else 80_000L,
        outageStartedEpochMs = 10_000L,
        outageStartBatteryPercent = 82,
        confirmedAtEpochMs = confirmedAt
    )

    private fun settings() = MonitorStore.Settings(
        setupCompleted = true,
        monitoringEnabled = true,
        outageDelayMs = 60_000L,
        restoreDelayMs = 30_000L,
        sendRestoreNotification = true,
        deviceName = "Garage monitor"
    )
}
