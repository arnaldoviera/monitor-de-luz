package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.integrations.alerts.ScheduledAlertStore

private enum class DurationUnit(val label: String, val milliseconds: Long) {
    MINUTES("Minutos", 60_000L),
    HOURS("Horas", 60 * 60_000L),
    DAYS("Días", 24 * 60 * 60_000L)
}

/** Independent controls for messages generated on a schedule rather than a transition. */
@Composable
internal fun ScheduledUpdatesSettingsContent(
    settings: ScheduledAlertStore.Settings,
    onChange: (ScheduledAlertStore.Settings) -> Unit
) {
    var expandedEditor by rememberSaveable { mutableStateOf<String?>(null) }
    ExpandableSettingsSection("Sin dato de la luz", if (settings.sourceUnavailableEnabled) "Activado" else "Apagado") {
        SettingSwitch(
            title = "Avisar si no puede medir",
            explanation = "Manda un mail si el teléfono no logra saber si hay luz.",
            checked = settings.sourceUnavailableEnabled,
            onCheckedChange = { onChange(settings.copy(sourceUnavailableEnabled = it)) }
        )
        Text(
            "Es un problema del monitor, no un corte.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (settings.sourceUnavailableEnabled) {
            SettingText("Avisar después de", formatCustomDelay(settings.sourceUnavailableDelayMs))
            IntervalEditorToggle(
                expanded = expandedEditor == "source",
                onClick = {
                    expandedEditor = if (expandedEditor == "source") null else "source"
                }
            )
            if (expandedEditor == "source") {
                DurationEditor(
                    selectedMs = settings.sourceUnavailableDelayMs,
                    presets = SOURCE_PRESETS,
                    onSelect = { onChange(settings.copy(sourceUnavailableDelayMs = it)) }
                )
            }
        }
    }

    ExpandableSettingsSection("Mail de \"el monitor funciona\"", if (settings.heartbeatEnabled) "Activado" else "Apagado") {
        SettingSwitch(
            title = "Mail de \"el monitor funciona\"",
            explanation = "Manda un mail cada tanto para confirmar que todo anda.",
            checked = settings.heartbeatEnabled,
            onCheckedChange = { onChange(settings.copy(heartbeatEnabled = it)) }
        )
        Text(
            "El primero llega cuando se cumple el plazo.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (settings.heartbeatEnabled) {
            SettingText("Cada", formatCustomDelay(settings.heartbeatIntervalMs))
            IntervalEditorToggle(
                expanded = expandedEditor == "heartbeat",
                onClick = {
                    expandedEditor = if (expandedEditor == "heartbeat") null else "heartbeat"
                }
            )
            if (expandedEditor == "heartbeat") {
                DurationEditor(
                    selectedMs = settings.heartbeatIntervalMs,
                    presets = HEARTBEAT_PRESETS,
                    onSelect = { onChange(settings.copy(heartbeatIntervalMs = it)) }
                )
            }
        }
    }

    ExpandableSettingsSection("Cortes largos", if (settings.outageUpdatesEnabled) "Activado" else "Apagado") {
        SettingSwitch(
            title = "Avisar que sigue el corte",
            explanation = "Manda un mail cada tanto mientras no vuelve la luz.",
            checked = settings.outageUpdatesEnabled,
            onCheckedChange = { onChange(settings.copy(outageUpdatesEnabled = it)) }
        )
        Text(
            "El primero llega cuando se cumple el plazo.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (settings.outageUpdatesEnabled) {
            SettingText("Cada", formatCustomDelay(settings.outageUpdateIntervalMs))
            IntervalEditorToggle(
                expanded = expandedEditor == "outage",
                onClick = {
                    expandedEditor = if (expandedEditor == "outage") null else "outage"
                }
            )
            if (expandedEditor == "outage") {
                DurationEditor(
                    selectedMs = settings.outageUpdateIntervalMs,
                    presets = OUTAGE_UPDATE_PRESETS,
                    onSelect = { onChange(settings.copy(outageUpdateIntervalMs = it)) }
                )
            }
        }
    }
}

@Composable
private fun IntervalEditorToggle(expanded: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier) {
        Text(if (expanded) "Listo" else "Cambiar plazo")
    }
}

@Composable
private fun DurationEditor(
    selectedMs: Long,
    presets: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit
) {
    var saveConfirmed by remember { mutableStateOf(false) }
    presets.forEach { (duration, label) ->
        Row(
            Modifier.fillMaxWidth().clickable { saveConfirmed = false; onSelect(duration) }.padding(vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selectedMs == duration, onClick = { saveConfirmed = false; onSelect(duration) })
            Text(label)
        }
    }
    val initialUnit = preferredUnit(selectedMs)
    var customValue by remember(selectedMs) {
        mutableStateOf((selectedMs / initialUnit.milliseconds).coerceAtLeast(1).toString())
    }
    var customUnit by remember(selectedMs) { mutableStateOf(initialUnit) }
    OutlinedTextField(
        value = customValue,
        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) { customValue = it; saveConfirmed = false } },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Otro plazo") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        DurationUnit.entries.forEach { unit ->
            Row(
                Modifier.clickable { customUnit = unit; saveConfirmed = false },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = customUnit == unit, onClick = { customUnit = unit; saveConfirmed = false })
                Text(unit.label, fontSize = 12.sp)
            }
        }
    }
    val customMs = customValue.toLongOrNull()?.let { value ->
        runCatching { Math.multiplyExact(value, customUnit.milliseconds) }.getOrNull()
    }
    Button(
        onClick = { customMs?.let { onSelect(it); saveConfirmed = true } },
        enabled = customMs in ScheduledAlertStore.INTERVAL_RANGE_MS && customMs != selectedMs,
        modifier = Modifier
    ) { Text("Guardar") }
    if (saveConfirmed) SaveConfirmation()
    Text(
        "De 1 minuto a 30 días",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp
    )
}

private fun preferredUnit(milliseconds: Long): DurationUnit = when {
    milliseconds % DurationUnit.DAYS.milliseconds == 0L -> DurationUnit.DAYS
    milliseconds % DurationUnit.HOURS.milliseconds == 0L -> DurationUnit.HOURS
    else -> DurationUnit.MINUTES
}

private val SOURCE_PRESETS = listOf(
    60_000L to "1 minuto",
    5 * 60_000L to "5 minutos (recomendado)",
    15 * 60_000L to "15 minutos",
    60 * 60_000L to "1 hora"
)

private val HEARTBEAT_PRESETS = listOf(
    6 * 60 * 60_000L to "6 horas",
    12 * 60 * 60_000L to "12 horas",
    24 * 60 * 60_000L to "1 día (recomendado)",
    7 * 24 * 60 * 60_000L to "7 días"
)

private val OUTAGE_UPDATE_PRESETS = listOf(
    15 * 60_000L to "15 minutos",
    60 * 60_000L to "1 hora",
    6 * 60 * 60_000L to "6 horas (recomendado)",
    12 * 60 * 60_000L to "12 horas",
    24 * 60 * 60_000L to "1 día"
)
