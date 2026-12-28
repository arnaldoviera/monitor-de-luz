package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.integrations.alerts.BatteryLowAlertPolicy
import com.flossypickle.poweroutagemonitor.storage.MonitorStore

/** Settings that directly affect detection and the monitoring device. */
@Composable
internal fun BatteryAlertSettingsContent(
    settings: MonitorStore.Settings,
    onChange: (Boolean, Int) -> Unit
) {
    SettingsCard {
        SettingSwitch(
            title = "Batería baja durante un corte",
            explanation = "Avisa cada vez que la batería del teléfono baja un escalón mientras sigue el corte.",
            checked = settings.batteryLowAlertEnabled,
            onCheckedChange = { onChange(it, settings.batteryLowAlertThreshold) }
        )
        Text(
            "Escalones: ${BatteryLowAlertPolicy.levels(settings.batteryLowAlertThreshold).joinToString(", ")}%. Un aviso por escalón en cada corte, aunque el teléfono se reinicie.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (settings.batteryLowAlertEnabled) {
            Text("Primer aviso al", fontWeight = FontWeight.Medium)
            BATTERY_LOW_ALERT_THRESHOLDS.forEach { value ->
                Row(
                    Modifier.fillMaxWidth().clickable { onChange(true, value) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.batteryLowAlertThreshold == value,
                        onClick = { onChange(true, value) }
                    )
                    Text(if (value == 30) "$value% (recomendado)" else "$value%")
                }
            }
        }
    }
}

@Composable
internal fun DeviceSettingsContent(
    settings: MonitorStore.Settings,
    onSave: (Long, Long, Boolean, String) -> Unit
) {
    var deviceName by remember { mutableStateOf(settings.deviceName) }
    var saveConfirmed by remember { mutableStateOf(false) }
    LaunchedEffect(settings.deviceName) { deviceName = settings.deviceName }

    SettingsCard {
        Text("Nombre del monitor", fontWeight = FontWeight.Medium)
        Text(
            "Encabeza el asunto de cada mail.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        OutlinedTextField(
            value = deviceName,
            onValueChange = { if (it.length <= 50) { deviceName = it; saveConfirmed = false } },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Nombre") }
        )
        Button(onClick = {
            onSave(
                settings.outageDelayMs,
                settings.restoreDelayMs,
                settings.sendRestoreNotification,
                deviceName
            )
            saveConfirmed = true
        }, enabled = deviceName.trim() != settings.deviceName) { Text("Guardar") }
        if (saveConfirmed) SaveConfirmation("Nombre guardado")
    }
}

@Composable
internal fun OutageTimingSettingsContent(
    settings: MonitorStore.Settings,
    onSave: (Long, Long, Boolean, String) -> Unit
) {
    SettingsCard {
        Text("Confirmar el corte después de", fontWeight = FontWeight.Medium)
        Text(
            "Si la luz vuelve antes, queda como microcorte y no avisa.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        DelayOptions(OUTAGE_DELAYS, settings.outageDelayMs) { value ->
            onSave(
                value,
                settings.restoreDelayMs,
                settings.sendRestoreNotification,
                settings.deviceName
            )
        }
    }
}

@Composable
internal fun RestorationSettingsContent(
    settings: MonitorStore.Settings,
    onSave: (Long, Long, Boolean, String) -> Unit
) {
    SettingsCard {
        Text("Confirmar la vuelta después de", fontWeight = FontWeight.Medium)
        Text(
            "Espera a que la luz esté estable.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        DelayOptions(RESTORE_DELAYS, settings.restoreDelayMs) { value ->
            onSave(
                settings.outageDelayMs,
                value,
                settings.sendRestoreNotification,
                settings.deviceName
            )
        }
        SettingSwitch(
            title = "Avisar cuando vuelve",
            explanation = "Manda un mail cuando vuelve la luz.",
            checked = settings.sendRestoreNotification,
            onCheckedChange = { enabled ->
                onSave(
                    settings.outageDelayMs,
                    settings.restoreDelayMs,
                    enabled,
                    settings.deviceName
                )
            }
        )
    }
}

private val OUTAGE_DELAYS = listOf(
    0L to "Al instante",
    10_000L to "10 segundos",
    30_000L to "30 segundos",
    60_000L to "1 minuto",
    120_000L to "2 minutos",
    300_000L to "5 minutos",
    600_000L to "10 minutos"
)

private val RESTORE_DELAYS = listOf(
    0L to "Al instante",
    10_000L to "10 segundos",
    30_000L to "30 segundos",
    60_000L to "1 minuto",
    120_000L to "2 minutos"
)

private val BATTERY_LOW_ALERT_THRESHOLDS = listOf(10, 15, 20, 25, 30)
