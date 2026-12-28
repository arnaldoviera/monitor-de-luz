package com.flossypickle.poweroutagemonitor.integrations.alerts

import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import kotlin.math.max

/** Creates provider-neutral user messages from confirmed state transitions. */
internal object AlertMessageFactory {
    fun testOutage(settings: MonitorStore.Settings, simulatedAtEpochMs: Long): AlertMessage =
        AlertMessage(
            eventId = "test-outage-$simulatedAtEpochMs",
            kind = AlertKind.TEST,
            title = "PRUEBA · ${settings.deviceName}: se cortó la luz",
            body = "Es una prueba, no hubo ningún corte."
        )

    fun testRestored(
        settings: MonitorStore.Settings,
        simulatedLostAtEpochMs: Long,
        simulatedRestoredAtEpochMs: Long
    ): AlertMessage = AlertMessage(
        eventId = "test-restored-$simulatedRestoredAtEpochMs",
        kind = AlertKind.TEST,
        title = "PRUEBA · ${settings.deviceName}: volvió la luz",
        body = "Es una prueba, no hubo ningún corte. Duración simulada: " +
            "${formatDuration(simulatedRestoredAtEpochMs - simulatedLostAtEpochMs)}."
    )

    fun testBatteryLow(
        settings: MonitorStore.Settings,
        simulatedAtEpochMs: Long,
        batteryPercent: Int = 30
    ): AlertMessage = AlertMessage(
        eventId = "test-battery-low-$simulatedAtEpochMs",
        kind = AlertKind.TEST,
        title = "PRUEBA · ${settings.deviceName}: sigue sin luz, queda $batteryPercent% de batería",
        body = "Es una prueba, la batería real no cambió."
    )

    fun forTransition(
        before: OutageEngine.State,
        after: OutageEngine.State,
        settings: MonitorStore.Settings,
        nowEpochMs: Long,
        history: () -> List<EventHistoryStore.Record>
    ): AlertMessage? {
        val outageConfirmed = after.phase == OutageEngine.Phase.OUTAGE &&
            before.phase in setOf(OutageEngine.Phase.POWERED, OutageEngine.Phase.PENDING_OUTAGE)
        if (outageConfirmed) return outage(after, settings, nowEpochMs, history())

        val restored = after.phase == OutageEngine.Phase.POWERED &&
            before.phase in setOf(OutageEngine.Phase.OUTAGE, OutageEngine.Phase.PENDING_RESTORE)
        if (restored && settings.sendRestoreNotification) {
            return restored(before, settings, OutageEngine.restoredAtEpochMs(before, nowEpochMs), nowEpochMs, history())
        }
        return null
    }

    /** One message per level: the level is part of the id, the outage keeps the delivery order. */
    fun batteryLow(
        outageStartedEpochMs: Long,
        level: Int,
        batteryPercent: Int,
        settings: MonitorStore.Settings,
        nowEpochMs: Long,
        history: List<EventHistoryStore.Record>
    ): AlertMessage = AlertMessage(
        eventId = "${eventId(outageStartedEpochMs)}-battery-$level",
        kind = AlertKind.BATTERY_LOW,
        title = "${settings.deviceName}: sigue sin luz, queda $batteryPercent% de batería",
        body = "Se cortó: ${AlertTime.short(outageStartedEpochMs, nowEpochMs)}. " +
            "Van ${formatDuration(nowEpochMs - outageStartedEpochMs)}.\n" +
            OutageCount.lastDay(history, OutageCount.Current(outageStartedEpochMs, null), nowEpochMs) +
            if (batteryPercent <= SHUTDOWN_WARNING_PERCENT) {
                "\nEl monitor puede apagarse. Si se apaga, no avisa la vuelta hasta que lo prendan."
            } else "",
        orderingKey = eventId(outageStartedEpochMs)
    )

    private fun outage(
        state: OutageEngine.State,
        settings: MonitorStore.Settings,
        nowEpochMs: Long,
        history: List<EventHistoryStore.Record>
    ): AlertMessage {
        val lostAt = state.outageStartedEpochMs ?: state.phaseSinceEpochMs
        return AlertMessage(
            eventId = eventId(lostAt),
            kind = AlertKind.OUTAGE,
            title = "${settings.deviceName}: se cortó la luz",
            body = "${AlertTime.short(lostAt, nowEpochMs)}." +
                state.outageStartBatteryPercent?.let { " Batería del monitor: $it%." }.orEmpty() +
                "\n" + OutageCount.lastDay(history, OutageCount.Current(lostAt, null), nowEpochMs)
        )
    }

    private fun restored(
        state: OutageEngine.State,
        settings: MonitorStore.Settings,
        restoredAt: Long,
        nowEpochMs: Long,
        history: List<EventHistoryStore.Record>
    ): AlertMessage {
        val lostAt = state.outageStartedEpochMs ?: state.phaseSinceEpochMs
        return AlertMessage(
            eventId = eventId(lostAt),
            kind = AlertKind.RESTORED,
            title = "${settings.deviceName}: volvió la luz",
            body = "${AlertTime.short(restoredAt, nowEpochMs)}. " +
                "El corte duró ${formatDuration(max(0, restoredAt - lostAt))}.\n" +
                OutageCount.lastDay(history, OutageCount.Current(lostAt, restoredAt), nowEpochMs)
        )
    }

    private fun eventId(lostAt: Long) = "power-event-$lostAt"

    private const val SHUTDOWN_WARNING_PERCENT = 5

    internal fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs.coerceAtLeast(0) / 1_000L
        val hours = totalSeconds / 3_600
        val minutes = totalSeconds % 3_600 / 60
        val seconds = totalSeconds % 60
        return buildList {
            if (hours > 0) add("$hours h")
            if (minutes > 0) add("$minutes min")
            if (seconds > 0 || isEmpty()) add("$seconds s")
        }.joinToString(" ")
    }
}
