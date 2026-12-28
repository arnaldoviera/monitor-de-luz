package com.flossypickle.poweroutagemonitor.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.audible.AudibleAlarmStore

/** The complete local-alarm settings feature, isolated from the settings navigator. */
@Composable
internal fun AudibleAlarmSettingsContent(
    audibleSettings: AudibleAlarmStore.Settings,
    audibleAlarmActive: Boolean,
    exactAlarmAccessGranted: Boolean,
    onAudibleSettingsChange: (AudibleAlarmStore.Settings) -> Unit,
    onDismissAudibleAlarm: () -> Unit,
    onTestAudibleAlarm: () -> Unit
) {
    val context = LocalContext.current
    val soundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pickedRingtoneUri(result.data)?.let { selected ->
                onAudibleSettingsChange(audibleSettings.copy(soundUri = selected.toString()))
            }
        }
    }

    SettingsCard {
        SettingSwitch(
            title = "Alarma sonora",
            explanation = "El teléfono suena cuando se confirma un corte.",
            checked = audibleSettings.enabled,
            onCheckedChange = {
                onAudibleSettingsChange(audibleSettings.copy(enabled = it))
            }
        )
        if (audibleAlarmActive) {
            OutlinedButton(
                onClick = onDismissAudibleAlarm,
                modifier = Modifier
            ) { Text("Apagar la alarma") }
        }
        OutlinedButton(
            onClick = onTestAudibleAlarm,
            modifier = Modifier
        ) { Text("Probar 5 segundos") }
    }
    ExpandableSettingsSection("Sonido", "Elegí el tono") {
        Text("Sonido", fontWeight = FontWeight.Medium)
        Text(
            "Para callarla, tocá \"Apagar sonido\" en la notificación. Los mails siguen saliendo.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        SettingText(
            "Elegido",
            audibleSettings.soundUri?.let { ringtoneTitle(context, it) } ?: "Bip de la app"
        )
        OutlinedButton(
            onClick = {
                soundPicker.launch(
                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(
                            RingtoneManager.EXTRA_RINGTONE_TYPE,
                            RingtoneManager.TYPE_ALARM
                        )
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(
                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                            audibleSettings.soundUri?.let(Uri::parse)
                                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        )
                )
            },
            modifier = Modifier
        ) { Text("Elegir tono del teléfono") }
        if (audibleSettings.soundUri != null) {
            TextButton(
                onClick = {
                    onAudibleSettingsChange(audibleSettings.copy(soundUri = null))
                },
                modifier = Modifier
            ) { Text("Usar el bip de la app") }
        }
        Text(
            "Si el tono no abre, suena el bip de la app.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
    }
    ExpandableSettingsSection("Repetición", "Cada cuánto suena") {
        Text("Se repite", fontWeight = FontWeight.Medium)
        AUDIBLE_REPEAT_INTERVALS.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    onAudibleSettingsChange(audibleSettings.copy(repeatIntervalMs = value))
                }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = audibleSettings.repeatIntervalMs == value,
                    onClick = {
                        onAudibleSettingsChange(audibleSettings.copy(repeatIntervalMs = value))
                    }
                )
                Text(label)
            }
        }
        Text("Precisión", fontWeight = FontWeight.Medium)
        Text(
            "La aproximada gasta menos batería, pero puede demorarse.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        AudibleAlarmStore.ScheduleMode.entries.forEach { mode ->
            val label = when (mode) {
                AudibleAlarmStore.ScheduleMode.BEST_EFFORT -> "Aproximada (recomendado)"
                AudibleAlarmStore.ScheduleMode.EXACT -> "Exacta"
            }
            Row(
                Modifier.fillMaxWidth().clickable {
                    onAudibleSettingsChange(audibleSettings.copy(scheduleMode = mode))
                }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = audibleSettings.scheduleMode == mode,
                    onClick = {
                        onAudibleSettingsChange(audibleSettings.copy(scheduleMode = mode))
                    }
                )
                Text(label)
            }
        }
        if (audibleSettings.scheduleMode == AudibleAlarmStore.ScheduleMode.EXACT &&
            !exactAlarmAccessGranted
        ) {
            Text(
                "Android todavía no permite alarmas exactas.",
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp
            )
            OutlinedButton(
                onClick = { openExactAlarmSettings(context) },
                modifier = Modifier
            ) { Text("Permitir") }
        }
    }
    ExpandableSettingsSection("Batería y volumen", "Cuándo se calla y qué tan fuerte suena") {
        Text("Cuidar la batería", fontWeight = FontWeight.Medium)
        Text(
            "Deja de sonar cuando la batería baja a este nivel.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        AUDIBLE_BATTERY_LIMITS.forEach { value ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    onAudibleSettingsChange(audibleSettings.copy(stopBatteryPercent = value))
                }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = audibleSettings.stopBatteryPercent == value,
                    onClick = {
                        onAudibleSettingsChange(audibleSettings.copy(stopBatteryPercent = value))
                    }
                )
                Text("Callar al $value%")
            }
        }
        SettingSwitch(
            title = "Volumen al máximo",
            explanation = "Lo sube en cada bip y después lo baja.",
            checked = audibleSettings.useMaximumVolume,
            onCheckedChange = {
                onAudibleSettingsChange(audibleSettings.copy(useMaximumVolume = it))
            }
        )
        Text(
            "También se calla cuando vuelve la luz.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
    }

}

private val AUDIBLE_REPEAT_INTERVALS = listOf(
    60_000L to "Cada minuto",
    5 * 60_000L to "Cada 5 minutos (recomendado)",
    15 * 60_000L to "Cada 15 minutos",
    30 * 60_000L to "Cada 30 minutos",
    60 * 60_000L to "Cada hora"
)

private val AUDIBLE_BATTERY_LIMITS = listOf(10, 20, 30, 40)

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val primary = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.parse("package:${context.packageName}")
    )
    val fallback = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { context.startActivity(primary) }
        .recoverCatching { context.startActivity(fallback) }
}

@Suppress("DEPRECATION")
private fun pickedRingtoneUri(intent: Intent?): Uri? = if (Build.VERSION.SDK_INT >= 33) {
    intent?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
} else {
    intent?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}

private fun ringtoneTitle(context: Context, uri: String): String = runCatching {
    RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context)
}.getOrNull()?.takeIf(String::isNotBlank) ?: "Tono del teléfono"
