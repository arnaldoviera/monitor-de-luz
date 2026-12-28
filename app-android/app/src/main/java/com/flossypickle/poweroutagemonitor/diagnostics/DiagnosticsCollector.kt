package com.flossypickle.poweroutagemonitor.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.monitoring.MonitoringService
import com.flossypickle.poweroutagemonitor.monitoring.PowerSnapshot
import com.flossypickle.poweroutagemonitor.integrations.alerts.BatteryLowAlertPolicy
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.telegram.TelegramConfigStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.ResendEmailConfigStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.GmailSmtpConfigStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.sms.SmsConfigStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertQueueEngine
import com.flossypickle.poweroutagemonitor.storage.AlertQueueStore
import com.flossypickle.poweroutagemonitor.storage.OperationalHistoryStore
import com.flossypickle.poweroutagemonitor.audible.AudibleAlarmCoordinator
import com.flossypickle.poweroutagemonitor.audible.AudibleAlarmStore
import com.flossypickle.poweroutagemonitor.integrations.power.PowerSourceStore
import com.flossypickle.poweroutagemonitor.configuration.BackupScheduleStore
import java.text.DateFormat
import java.util.Date

internal data class DiagnosticsReport(
    val appVersion: String,
    val androidVersion: String,
    val device: String,
    val monitoringEnabled: Boolean,
    val serviceRunning: Boolean,
    val phase: OutageEngine.Phase,
    val externalPower: Boolean?,
    val batteryPercent: Int?,
    val batteryTemperature: String,
    val lastObservation: String,
    val internetAvailable: Boolean,
    val batteryOptimizationExcluded: Boolean,
    val backgroundRestricted: Boolean,
    val notificationsAllowed: Boolean,
    val bootStartupConfigured: Boolean = true,
    val configuredPowerProviders: String = "Android external power",
    val configuredAlertProviders: String = "Ninguno",
    val queuedDeliveries: Int = 0,
    val retryingDeliveries: Int = 0,
    val sentDeliveries: Int = 0,
    val failedDeliveries: Int = 0,
    val lastDeliveryError: String? = null,
    val batteryLowAlert: String = "Apagado",
    val audibleAlarmEnabled: Boolean = false,
    val audibleAlarmActive: Boolean = false,
    val audibleAlarmRepeatMinutes: Long = 5,
    val audibleAlarmScheduleMode: String = "Aproximada",
    val exactAlarmAccessGranted: Boolean = true,
    val audibleAlarmSound: String = "Bip de la app",
    val operationalInterruptions: Int = 0,
    val lastOperationalInterruption: String? = null,
    val automaticBackupEnabled: Boolean = false,
    val automaticBackupDestination: String = "Not connected",
    val automaticBackupFrequency: String = "Apagado",
    val automaticBackupRetainedCopies: Int = 0,
    val lastBackupSuccess: String = "Nunca",
    val lastBackupError: String? = null,
    val monitoringEvidence: List<String> = emptyList()
) {
    fun asPlainText(): String = buildString {
        appendLine("Diagnóstico del monitor de luz")
        appendLine("Versión: $appVersion")
        appendLine("Android: $androidVersion")
        appendLine("Teléfono: $device")
        appendLine("Monitoreo activado: ${yesNo(monitoringEnabled)}")
        appendLine("Monitoreo en marcha: ${yesNo(serviceRunning)}")
        appendLine("Estado: ${phaseLabel(phase)}")
        appendLine("Con corriente: ${externalPower?.let(::yesNo) ?: "Sin dato"}")
        appendLine("Batería: ${batteryPercent?.let { "$it%" } ?: "Sin dato"}")
        appendLine("Temperatura: $batteryTemperature")
        appendLine("Última lectura: $lastObservation")
        appendLine("Con internet: ${yesNo(internetAvailable)}")
        appendLine("Sin ahorro de batería: ${yesNo(batteryOptimizationExcluded)}")
        appendLine("Restringida en segundo plano: ${yesNo(backgroundRestricted)}")
        appendLine("Notificaciones permitidas: ${yesNo(notificationsAllowed)}")
        appendLine("Arranca solo: ${yesNo(bootStartupConfigured)}")
        appendLine("Mide la luz con: $configuredPowerProviders")
        appendLine("Avisos por: $configuredAlertProviders")
        appendLine("Avisos en espera: $queuedDeliveries")
        appendLine("Avisos por reintentar: $retryingDeliveries")
        appendLine("Avisos enviados: $sentDeliveries")
        appendLine("Avisos fallidos: $failedDeliveries")
        lastDeliveryError?.let { appendLine("Último error de envío: $it") }
        appendLine("Batería baja: $batteryLowAlert")
        appendLine("Alarma sonora: ${yesNo(audibleAlarmEnabled)}")
        appendLine("Alarma sonando: ${yesNo(audibleAlarmActive)}")
        appendLine("Se repite cada: ${formatMinutes(audibleAlarmRepeatMinutes)}")
        appendLine("Precisión: $audibleAlarmScheduleMode")
        appendLine("Permiso de alarma exacta: ${yesNo(exactAlarmAccessGranted)}")
        appendLine("Sonido: $audibleAlarmSound")
        appendLine("Interrupciones: $operationalInterruptions")
        lastOperationalInterruption?.let {
            appendLine("Última interrupción: $it")
        }
        appendLine("Registro técnico (milisegundos UTC):")
        monitoringEvidence.forEach { appendLine(it) }
    }

    private fun yesNo(value: Boolean) = if (value) "Sí" else "No"
}

internal fun phaseLabel(phase: OutageEngine.Phase): String = when (phase) {
    OutageEngine.Phase.WAITING -> "Esperando corriente"
    OutageEngine.Phase.POWERED -> "Hay luz"
    OutageEngine.Phase.PENDING_OUTAGE -> "Verificando un corte"
    OutageEngine.Phase.OUTAGE -> "Corte de luz"
    OutageEngine.Phase.PENDING_RESTORE -> "Verificando la vuelta"
}

internal fun formatMinutes(value: Long) = if (value == 1L) "1 minuto" else "$value minutos"

internal class DiagnosticsCollector(private val context: Context) {
    fun collect(
        settings: MonitorStore.Settings,
        state: OutageEngine.State,
        snapshot: PowerSnapshot?,
        lastObservationEpochMs: Long
    ): DiagnosticsReport {
        val telegram = TelegramConfigStore(context).config()
        val gmail = GmailSmtpConfigStore(context).config()
        val resend = ResendEmailConfigStore(context).config()
        val sms = SmsConfigStore(context).config()
        val deliveries = AlertQueueStore(context).read()
        val health = SystemHealthSnapshot.capture(context)
        val audibleSettings = AudibleAlarmStore(context).settings()
        val powerSourceStore = PowerSourceStore(context)
        val powerSourceStatus = powerSourceStore.lastStatus()
        val backupStore = BackupScheduleStore(context)
        val backupSettings = backupStore.settings()
        val backupStatus = backupStore.status()
        val operationalInterruptions = OperationalHistoryStore(context).read().filter {
            it.kind == OperationalHistoryStore.KIND_APP_RECOVERED ||
                it.kind == OperationalHistoryStore.KIND_MONITORING_RECOVERED
        }
        return DiagnosticsReport(
        appVersion = appVersionName(),
        androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        monitoringEnabled = settings.monitoringEnabled,
        serviceRunning = MonitoringService.isRunning,
        phase = state.phase,
        externalPower = snapshot?.externallyPowered,
        batteryPercent = snapshot?.batteryPercent,
        batteryTemperature = snapshot?.batteryTemperatureTenthsCelsius?.let {
            String.format(java.util.Locale.getDefault(), "%.1f °C", it / 10.0)
        } ?: "Sin dato",
        lastObservation = if (lastObservationEpochMs > 0) {
            DateFormat.getDateTimeInstance().format(Date(lastObservationEpochMs))
        } else "Nunca",
        internetAvailable = health.internetAvailable,
        batteryOptimizationExcluded = health.batteryOptimizationExcluded,
        backgroundRestricted = health.backgroundRestricted,
        notificationsAllowed = health.notificationsAllowed,
        configuredPowerProviders = when (powerSourceStore.selectedSource()) {
            PowerSourceStore.Source.ANDROID_CHARGER -> "Cargador"
            PowerSourceStore.Source.ECOFLOW_ACCOUNT -> "PowerOcean account (experimental) · " + (powerSourceStatus?.availability?.name?.lowercase() ?: "unknown")
            PowerSourceStore.Source.ECOFLOW_MODBUS -> buildString {
                append("EcoFlow PowerOcean (active)")
                if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(
                        "android.permission.ACCESS_LOCAL_NETWORK"
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    append(" · local network permission missing")
                }
                powerSourceStatus?.takeIf { it.source == PowerSourceStore.Source.ECOFLOW_MODBUS }
                    ?.let { append(" · ${it.availability.name.lowercase()}") }
            }
        },
        configuredAlertProviders = buildList {
            if (telegram.enabled) add("Telegram enabled (${telegram.destinations.size})")
            else if (telegram.hasToken) add("Telegram saved, disabled")
            if (gmail.enabled) add("Gmail (${gmail.recipients.size})")
            else if (gmail.hasAppPassword) add("Gmail apagado")
            if (resend.enabled) add("Resend enabled (${resend.recipients.size})")
            else if (resend.hasApiKey) add("Resend saved, disabled")
            if (sms.enabled) add("SMS enabled (${sms.recipients.size})")
            else if (sms.recipients.isNotEmpty()) add("SMS saved, disabled")
        }.ifEmpty { listOf("Ninguno") }.joinToString(" · "),
        queuedDeliveries = deliveries.count {
            it.status == AlertQueueEngine.Status.PENDING || it.status == AlertQueueEngine.Status.IN_FLIGHT
        },
        retryingDeliveries = deliveries.count { it.status == AlertQueueEngine.Status.RETRYING },
        sentDeliveries = deliveries.count { it.status == AlertQueueEngine.Status.SENT },
        failedDeliveries = deliveries.count { it.status == AlertQueueEngine.Status.FAILED },
        lastDeliveryError = deliveries.asReversed().firstNotNullOfOrNull { it.lastError },
        batteryLowAlert = if (settings.batteryLowAlertEnabled) {
            "Avisa al ${BatteryLowAlertPolicy.levels(settings.batteryLowAlertThreshold).joinToString()}%"
        } else "Apagado",
        audibleAlarmEnabled = audibleSettings.enabled,
        audibleAlarmActive = AudibleAlarmCoordinator(context).isActive(state, snapshot),
        audibleAlarmRepeatMinutes = audibleSettings.repeatIntervalMs / 60_000L,
        audibleAlarmScheduleMode = if (audibleSettings.scheduleMode == AudibleAlarmStore.ScheduleMode.EXACT) {
            "Exacta"
        } else "Aproximada",
        exactAlarmAccessGranted = AudibleAlarmCoordinator(context).exactAccessGranted(),
        audibleAlarmSound = if (audibleSettings.soundUri == null) {
            "Bip de la app"
        } else {
            "Tono del teléfono"
        },
        operationalInterruptions = operationalInterruptions.size,
        lastOperationalInterruption = operationalInterruptions.maxByOrNull {
            it.timestampEpochMs
        }?.let {
            DateFormat.getDateTimeInstance().format(Date(it.timestampEpochMs))
        },
        automaticBackupEnabled = backupSettings.enabled,
        automaticBackupDestination = backupSettings.folderLabel ?: "Not connected",
        automaticBackupFrequency = if (backupSettings.enabled) {
            when (backupSettings.intervalHours) {
                24L -> "Every day"
                168L -> "Every 7 days"
                else -> "Every ${backupSettings.intervalHours} hours"
            }
        } else "Apagado",
        automaticBackupRetainedCopies = backupSettings.retainedCopies,
        lastBackupSuccess = backupStatus.lastSuccessAtEpochMs?.let {
            DateFormat.getDateTimeInstance().format(Date(it))
        } ?: "Nunca",
        lastBackupError = backupStatus.lastError,
        monitoringEvidence = MonitoringEvidenceStore(context).read()
        )
    }

    @Suppress("DEPRECATION")
    private fun appVersionName(): String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "Sin dato"
    }.getOrDefault("Sin dato")
}
