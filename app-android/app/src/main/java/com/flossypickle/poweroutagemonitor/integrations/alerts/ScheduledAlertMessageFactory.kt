package com.flossypickle.poweroutagemonitor.integrations.alerts

import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.monitoring.PowerSnapshot
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import com.flossypickle.poweroutagemonitor.storage.MonitorStore

internal object ScheduledAlertMessageFactory {
    fun create(
        notice: ScheduledAlertPolicy.Notice,
        monitorSettings: MonitorStore.Settings,
        monitorState: OutageEngine.State,
        snapshot: PowerSnapshot,
        sourceReadable: Boolean,
        nowEpochMs: Long,
        history: List<EventHistoryStore.Record>
    ): AlertMessage = when (notice) {
        is ScheduledAlertPolicy.Notice.SourceUnavailable -> AlertMessage(
            eventId = "source-unavailable-${notice.sinceEpochMs}",
            kind = AlertKind.SOURCE_UNAVAILABLE,
            title = "${monitorSettings.deviceName}: no sé si hay luz",
            body = "Sin dato desde: ${AlertTime.short(notice.sinceEpochMs, nowEpochMs)}. Esto no confirma un corte."
        )
        is ScheduledAlertPolicy.Notice.SourceAvailableAgain -> AlertMessage(
            eventId = "source-unavailable-${notice.sinceEpochMs}",
            kind = AlertKind.SOURCE_RESTORED,
            title = "${monitorSettings.deviceName}: el monitor volvió a leer",
            body = "${gridStatus(monitorState, sourceReadable)}. " +
                "Estuvo ${AlertMessageFactory.formatDuration(nowEpochMs - notice.sinceEpochMs)} sin dato."
        )
        is ScheduledAlertPolicy.Notice.Heartbeat -> AlertMessage(
            eventId = "heartbeat-${notice.scheduledAtEpochMs}",
            kind = AlertKind.HEARTBEAT,
            title = "${monitorSettings.deviceName}: el monitor funciona",
            body = "${gridStatus(monitorState, sourceReadable)}.${battery(snapshot)}\n" +
                OutageCount.lastDay(history, confirmedOutage(monitorState), nowEpochMs)
        )
        is ScheduledAlertPolicy.Notice.OutageUpdate -> AlertMessage(
            eventId = "outage-update-${notice.outageStartedEpochMs}-${notice.scheduledAtEpochMs}",
            kind = AlertKind.OUTAGE_UPDATE,
            title = "${monitorSettings.deviceName}: sigue sin luz",
            body = "Van ${AlertMessageFactory.formatDuration(nowEpochMs - notice.outageStartedEpochMs)}.${battery(snapshot)}\n" +
                OutageCount.lastDay(history, OutageCount.Current(notice.outageStartedEpochMs, null), nowEpochMs),
            orderingKey = "power-event-${notice.outageStartedEpochMs}"
        )
    }

    private fun battery(snapshot: PowerSnapshot): String =
        snapshot.batteryPercent?.let { " Batería del monitor: $it%." }.orEmpty()

    /** Same rule as the board: an outage still being verified does not count. */
    private fun confirmedOutage(state: OutageEngine.State): OutageCount.Current? =
        state.outageStartedEpochMs?.takeIf {
            state.phase == OutageEngine.Phase.OUTAGE || state.phase == OutageEngine.Phase.PENDING_RESTORE
        }?.let { OutageCount.Current(it, null) }

    private fun gridStatus(state: OutageEngine.State, sourceReadable: Boolean): String = when {
        !sourceReadable -> "Sin dato"
        state.phase == OutageEngine.Phase.POWERED -> "Hay luz"
        state.phase == OutageEngine.Phase.PENDING_OUTAGE -> "Verificando un posible corte"
        state.phase == OutageEngine.Phase.OUTAGE -> "Corte confirmado"
        state.phase == OutageEngine.Phase.PENDING_RESTORE -> "Verificando si volvió la luz"
        else -> "Esperando corriente para empezar"
    }
}
