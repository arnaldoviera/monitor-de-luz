package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import com.flossypickle.poweroutagemonitor.storage.OperationalHistoryStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertDeliverySummary
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.Locale

@Composable
internal fun HistoryScreen(
    records: List<EventHistoryStore.Record>,
    operationalRecords: List<OperationalHistoryStore.Record>,
    monitorState: OutageEngine.State,
    deliverySummaries: Map<String, AlertDeliverySummary.Event>,
    padding: PaddingValues
) {
    var filter by rememberSaveable { mutableStateOf("Todo") }
    val timeline = (
        records.map { TimelineEntry.Power(it) } +
            operationalRecords.map { TimelineEntry.Operation(it) }
        ).sortedByDescending(TimelineEntry::timestampEpochMs).filter {
            when (filter) { "Cortes" -> it is TimelineEntry.Power; "App" -> it is TimelineEntry.Operation; else -> true }
        }
    LazyColumn(
        Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Historial", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold) }
        item {
            CompactActions {
                listOf("Todo", "Cortes", "App").forEach { label ->
                    FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) })
                }
            }
            Text("${timeline.size} registros", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (monitorState.phase == OutageEngine.Phase.OUTAGE ||
            monitorState.phase == OutageEngine.Phase.PENDING_RESTORE
        ) {
            item {
                EventCard("Corte en curso", monitorState.outageStartedEpochMs ?: 0,
                    null, monitorState.outageStartBatteryPercent, null,
                    monitorState.outageStartBatteryTemperatureTenthsCelsius, null,
                    deliverySummaries[eventId(monitorState.outageStartedEpochMs ?: 0)])
            }
        }
        if (timeline.isEmpty()) {
            item {
                OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (filter == "Todo") "Todavía no hay registros" else "Sin registros", fontWeight = FontWeight.Medium)
                        Text("Acá vas a ver los cortes.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        items(timeline) { entry ->
            when (entry) {
                is TimelineEntry.Power -> {
                    val record = entry.record
                    EventCard(
                        title = if (record.kind == EventHistoryStore.KIND_BRIEF_INTERRUPTION) {
                            "Microcorte"
                        } else "Corte de luz",
                        startedAt = record.powerLostAtEpochMs,
                        restoredAt = record.restoredAtEpochMs,
                        startBattery = record.startingBatteryPercent,
                        endBattery = record.endingBatteryPercent,
                        startTemperature = record.startingBatteryTemperatureTenthsCelsius,
                        endTemperature = record.endingBatteryTemperatureTenthsCelsius,
                        deliverySummary = deliverySummaries[eventId(record.powerLostAtEpochMs)]
                    )
                }
                is TimelineEntry.Operation -> OperationalCard(entry.record)
            }
        }
    }
}

private sealed interface TimelineEntry {
    val timestampEpochMs: Long

    data class Power(val record: EventHistoryStore.Record) : TimelineEntry {
        override val timestampEpochMs = record.restoredAtEpochMs
    }

    data class Operation(val record: OperationalHistoryStore.Record) : TimelineEntry {
        override val timestampEpochMs = record.timestampEpochMs
    }
}

@Composable
private fun OperationalCard(record: OperationalHistoryStore.Record) {
    var expanded by rememberSaveable(record.kind, record.timestampEpochMs) { mutableStateOf(false) }
    val title = when (record.kind) {
        "REMOTE_COMMAND" -> "Control por Telegram"
        OperationalHistoryStore.KIND_APP_OPENED -> "App abierta"
        OperationalHistoryStore.KIND_APP_RECOVERED -> "La app se cerró sin aviso"
        OperationalHistoryStore.KIND_APP_UPDATED -> "App actualizada"
        OperationalHistoryStore.KIND_APP_REBOOTED -> "App abierta tras reiniciar"
        OperationalHistoryStore.KIND_APP_CLOSED -> "App cerrada"
        OperationalHistoryStore.KIND_MONITORING_STARTED -> "Monitoreo iniciado"
        OperationalHistoryStore.KIND_MONITORING_STOPPED -> "Monitoreo detenido"
        OperationalHistoryStore.KIND_MONITORING_RECOVERED -> "El monitoreo se interrumpió"
        OperationalHistoryStore.KIND_MONITORING_UPDATED -> "Monitoreo activo tras actualizar"
        OperationalHistoryStore.KIND_MONITORING_REBOOTED -> "Monitoreo activo tras reiniciar"
        OperationalHistoryStore.KIND_BACKUP_RESTORED -> "Copia restaurada"
        else -> "Evento de la app"
    }
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (record.kind in setOf(
                    OperationalHistoryStore.KIND_MONITORING_RECOVERED,
                    OperationalHistoryStore.KIND_APP_RECOVERED
                )) {
                MaterialTheme.colorScheme.errorContainer
            } else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM)
                    .format(Date(record.timestampEpochMs))
            )
            if (record.kind in setOf(OperationalHistoryStore.KIND_APP_RECOVERED, OperationalHistoryStore.KIND_MONITORING_RECOVERED)) {
                Text("El monitor arrancó sin registrar cuándo se detuvo.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton({ expanded = !expanded }) { Text(if (expanded) "Ocultar" else "Detalles") }
            if (expanded) Text(record.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EventCard(
    title: String,
    startedAt: Long,
    restoredAt: Long?,
    startBattery: Int?,
    endBattery: Int?,
    startTemperature: Int?,
    endTemperature: Int?,
    deliverySummary: AlertDeliverySummary.Event?
) {
    var expanded by rememberSaveable(startedAt, restoredAt) { mutableStateOf(false) }
    val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM)
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (startedAt > 0) Text("Se cortó: ${formatter.format(Date(startedAt))}")
            if (restoredAt != null) {
                Text("Volvió: ${formatter.format(Date(restoredAt))}")
                Text("Duración: ${formatDuration(restoredAt - startedAt)}")
            }
            TextButton({ expanded = !expanded }) { Text(if (expanded) "Ocultar" else "Detalles") }
            if (expanded) {
            val batteryText = when {
                startBattery != null && endBattery != null -> "$startBattery% → $endBattery%"
                startBattery != null -> "$startBattery% al cortarse"
                else -> null
            }
            batteryText?.let { Text("Batería: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val temperatureText = when {
                startTemperature != null && endTemperature != null ->
                    "${formatTemperature(startTemperature)} → ${formatTemperature(endTemperature)}"
                startTemperature != null -> "${formatTemperature(startTemperature)} al cortarse"
                else -> null
            }
            temperatureText?.let {
                Text("Temperatura: $it", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            }
            deliverySummary?.let {
                Text("Avisos: ${it.label()}", color = when {
                    it.failed > 0 -> MaterialTheme.colorScheme.error
                    it.retrying > 0 || it.pending > 0 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                })
            }
        }
    }
}

private fun formatTemperature(tenthsCelsius: Int): String =
    String.format(Locale.getDefault(), "%.1f °C", tenthsCelsius / 10.0)

private fun eventId(powerLostAtEpochMs: Long) = "power-event-$powerLostAtEpochMs"

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(durationMs.coerceAtLeast(0))
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return buildList {
        if (hours > 0) add("${hours}h")
        if (minutes > 0 || hours > 0) add("${minutes}m")
        add("${seconds}s")
    }.joinToString(" ")
}
