package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.BorderStroke
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.diagnostics.DiagnosticsCollector
import com.flossypickle.poweroutagemonitor.diagnostics.DiagnosticsReport
import com.flossypickle.poweroutagemonitor.diagnostics.formatMinutes
import com.flossypickle.poweroutagemonitor.diagnostics.phaseLabel
import com.flossypickle.poweroutagemonitor.guidance.DeviceGuidance
import com.flossypickle.poweroutagemonitor.monitoring.PowerSnapshot
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertDeliverySummary

@Composable
internal fun DiagnosticsScreen(
    settings: MonitorStore.Settings,
    state: OutageEngine.State,
    snapshot: PowerSnapshot?,
    lastObservationEpochMs: Long,
    deliverySummaries: Map<String, AlertDeliverySummary.Event>,
    padding: PaddingValues,
    onRetryFailedDeliveries: () -> Unit,
    onClearDeliveryRecords: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val collector = remember(context) { DiagnosticsCollector(context) }
    var report by remember(settings, state, snapshot, lastObservationEpochMs, deliverySummaries) {
        mutableStateOf(collector.collect(settings, state, snapshot, lastObservationEpochMs))
    }
    var confirmClearDeliveries by remember { mutableStateOf(false) }
    val refresh = {
        report = collector.collect(settings, state, snapshot, lastObservationEpochMs)
    }
    val guidance = remember { DeviceGuidance.forManufacturer(Build.MANUFACTURER) }
    val exportReport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "w")?.bufferedWriter()?.use {
                    it.write(report.asPlainText())
                } ?: error("No se pudo abrir el archivo.")
            }.fold(
                onSuccess = {
                    Toast.makeText(context, "Diagnóstico guardado", Toast.LENGTH_SHORT).show()
                },
                onFailure = {
                    Toast.makeText(context, "No se pudo guardar el diagnóstico", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp).widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) { Text(if (LocalDashboardReturn.current != null) "‹ Inicio" else "‹ Ajustes") }
        Text("Diagnóstico", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold)
        Text("Cómo está el monitor. No incluye contraseñas.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (report.monitoringEnabled && !report.serviceRunning) {
            DiagnosticCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Text("El monitoreo no está andando", fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text("Apagá y volvé a prender el monitoreo en Inicio.",
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        if (report.monitoringEnabled && report.backgroundRestricted) {
            DiagnosticCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Text("Android limita la app", fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text("Sacá la restricción de batería de esta app.",
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        if (report.monitoringEnabled && !report.notificationsAllowed) {
            DiagnosticCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Text("Notificación bloqueada", fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text("El monitor puede andar igual, pero no lo vas a ver.",
                    color = MaterialTheme.colorScheme.onErrorContainer)
                OutlinedButton(
                    onClick = { openNotificationSettings(context) },
                    modifier = Modifier
                ) { Text("Permitir notificaciones") }
            }
        }

        Text("Monitoreo", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
        DiagnosticCard {
            DiagnosticRow("Activado", yesNo(report.monitoringEnabled))
            DiagnosticRow("En marcha", yesNo(report.serviceRunning))
            DiagnosticRow("Estado", phaseLabel(report.phase))
            DiagnosticRow("Con corriente", report.externalPower?.let(::yesNo) ?: "Sin dato")
            DiagnosticRow("Batería", report.batteryPercent?.let { "$it%" } ?: "Sin dato")
            DiagnosticRow("Temperatura", report.batteryTemperature)
            DiagnosticRow("Última lectura", report.lastObservation)
        }

        ExpandableSettingsSection("Avisos", "Conexión y mails enviados") {
            DiagnosticRow("Internet", if (report.internetAvailable) "Conectado" else "Sin conexión")
            DiagnosticRow("Notificaciones", if (report.notificationsAllowed) "Permitidas" else "Bloqueadas")
            DiagnosticRow("Mide la luz con", report.configuredPowerProviders)
            DiagnosticRow("Avisos por", report.configuredAlertProviders)
            DiagnosticRow("Batería baja", report.batteryLowAlert)
            DiagnosticRow("En espera", report.queuedDeliveries.toString())
            DiagnosticRow("Por reintentar", report.retryingDeliveries.toString())
            DiagnosticRow("Enviados", report.sentDeliveries.toString())
            DiagnosticRow("Fallidos", report.failedDeliveries.toString())
            report.lastDeliveryError?.let { error ->
                Text("Último error: $error", color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp)
            }
            if (report.failedDeliveries > 0) {
                Button(
                    onClick = {
                        onRetryFailedDeliveries()
                        refresh()
                    },
                    modifier = Modifier
                ) { Text("Reintentar fallidos") }
            }
            if (report.sentDeliveries + report.failedDeliveries > 0) {
                if (!confirmClearDeliveries) {
                    TextButton(onClick = { confirmClearDeliveries = true }) {
                        Text("Borrar registro de envíos")
                    }
                } else {
                    Text("Borra el detalle de los envíos. El historial de cortes queda.",
                        color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactActions {
                            Button(onClick = {
                                onClearDeliveryRecords()
                                confirmClearDeliveries = false
                                refresh()
                            }) { Text("Borrar") }
                            TextButton(onClick = { confirmClearDeliveries = false }) { Text("Cancelar") }
                        }
                    }
                }
            }
        }

        ExpandableSettingsSection("Segundo plano", "Batería, arranque e interrupciones") {
            DiagnosticRow("Arranca solo", if (report.bootStartupConfigured) "Sí" else "Sin conexión")
            DiagnosticRow("Ahorro de batería",
                if (report.batteryOptimizationExcluded) "Sin límites" else "Lo maneja Android")
            DiagnosticRow("Restricción",
                if (report.backgroundRestricted) "Restringida" else "Ninguna")
            DiagnosticRow("Interrupciones", report.operationalInterruptions.toString())
            report.lastOperationalInterruption?.let {
                DiagnosticRow("Última interrupción", it)
            }
            CompactActions {
                OutlinedButton(
                    onClick = { openAppSettings(context) },
                    modifier = Modifier
                ) { Text("Ajustes de Android para esta app") }
                TextButton(
                    onClick = { openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                ) { Text("Ver ahorro de batería") }
            }
        }

        ExpandableSettingsSection("Alarma sonora", "Sonido y repetición") {
            DiagnosticRow("Activado", yesNo(report.audibleAlarmEnabled))
            DiagnosticRow("Sonando ahora", yesNo(report.audibleAlarmActive))
            DiagnosticRow("Se repite cada", formatMinutes(report.audibleAlarmRepeatMinutes))
            DiagnosticRow("Precisión", report.audibleAlarmScheduleMode)
            DiagnosticRow("Sonido", report.audibleAlarmSound)
            if (report.audibleAlarmScheduleMode == "Exacta") {
                DiagnosticRow(
                    "Permiso de alarma exacta",
                    if (report.exactAlarmAccessGranted) "Permitidas" else "Aproximada"
                )
            }
        }

        ExpandableSettingsSection(guidance.title, "Qué revisar en el teléfono") {
            Text(guidance.summary, color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp)
            guidance.steps.forEachIndexed { index, step ->
                Text("${index + 1}. $step", style = MaterialTheme.typography.bodyMedium)
            }
        }

        ExpandableSettingsSection("Teléfono", "Versión, Android y modelo") {
            DiagnosticRow("Versión", report.appVersion)
            DiagnosticRow("Android", report.androidVersion)
            DiagnosticRow("Teléfono", report.device)
        }

        CompactActions {
            Button(onClick = refresh) { Text("Actualizar") }
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico del monitor de luz", report.asPlainText()))
                    Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
            ) { Text("Copiar") }
        }
        OutlinedButton(
            onClick = { exportReport.launch(diagnosticsFileName()) },
            modifier = Modifier
        ) { Text("Guardar como archivo") }
    }
}

private fun diagnosticsFileName(): String = "diagnostico-monitor-de-luz-${
    java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
}.txt"

@Composable
private fun DiagnosticCard(
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

private fun yesNo(value: Boolean) = if (value) "Sí" else "No"

private fun openBatteryOptimizationSettings(context: Context) {
    val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(primary) }
        .recoverCatching { context.startActivity(fallback) }
}

private fun openAppSettings(context: Context) {
    val primary = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(primary) }
        .recoverCatching { context.startActivity(fallback) }
}

private fun openNotificationSettings(context: Context) {
    val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(primary) }
        .recoverCatching { context.startActivity(fallback) }
}
