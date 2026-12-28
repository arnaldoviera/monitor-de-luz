package com.flossypickle.poweroutagemonitor.integrations.alerts.telegram

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.flossypickle.poweroutagemonitor.monitoring.*
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.storage.OperationalHistoryStore
import com.flossypickle.poweroutagemonitor.audible.AudibleAlarmCoordinator
import com.flossypickle.poweroutagemonitor.integrations.alerts.*
import com.flossypickle.poweroutagemonitor.integrations.power.PowerSourceStore
import com.flossypickle.poweroutagemonitor.integrations.power.SourceEvidencePresentation
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.integrations.healthcheck.HealthcheckStore

/** All remotely permitted actions live here; credentials and electrical controls are excluded. */
internal class TelegramRemoteActions(private val context: Context) {
    fun execute(command: TelegramRemotePolicy.Command): String {
        val monitor = MonitorStore(context); val source = PowerSourceStore(context); val remote = TelegramRemoteStore(context)
        val result = when (command.name) {
            "status" -> status()
            "help" -> TelegramRemotePolicy.commands.joinToString("\n") { "/${it.first}: ${it.second}" } +
                "\n/quiet solo silencia los avisos de Telegram; el mail sigue."
            "stop_sound" -> { AudibleAlarmCoordinator(context).dismissCurrent(); MonitoringService.refreshNotification(context)
                "Alarma sonora apagada. Un corte nuevo puede volver a sonar." }
            "quiet" -> {
                val minutes = if (command.argument.isBlank()) remote.settings().quietMinutes else command.argument.toIntOrNull()
                if (minutes == null || minutes !in 1..1440) "Usá /quiet o /quiet 60 (de 1 a 1440 minutos)."
                else { remote.quiet(System.currentTimeMillis() + minutes * 60_000L)
                    "Avisos de Telegram silenciados hasta ${time(remote.settings().quietUntilEpochMs)}. Los avisos por mail siguen." }
            }
            "unquiet" -> { remote.quiet(0); "Avisos de Telegram reanudados. Lo que pasó durante el silencio no se reenvía." }
            "monitor_on", "monitor_off" -> {
                val enabled = command.name == "monitor_on"
                monitor.setMonitoringEnabled(enabled)
                if (enabled) { monitor.setRestoredDeliveriesPaused(false); AlertDeliveryCoordinator(context).materializePending() }
                else { DeadlineScheduler(context).cancel(); ScheduledAlertCoordinator(context).stop(); AudibleAlarmCoordinator(context).stop() }
                MonitoringService.syncHosting(context)
                if (enabled) "Monitoreo activo." else "Monitoreo detenido: no voy a avisar cortes. La señal de vida también se detiene. Mandá /monitor_on para reactivarlo."
            }
            "check_ecoflow" -> when {
                !monitor.settings().monitoringEnabled -> "El monitoreo está detenido. Mandá /monitor_on primero."
                source.selectedSource() != PowerSourceStore.Source.ECOFLOW_ACCOUNT -> "Select and configure EcoFlow account monitoring in the app first."
                source.powerOceanAssistancePaused() -> "EcoFlow is paused. Send /ecoflow_on first."
                else -> { MonitoringService.requestPowerOceanCheck(context)
                    "EcoFlow check requested. Send /status shortly to see the last check, current readings and result. A completed failed/inconclusive check can send a warning." }
            }
            "ecoflow_hourly" -> when {
                !monitor.settings().monitoringEnabled -> "El monitoreo está detenido. Mandá /monitor_on primero."
                source.selectedSource() != PowerSourceStore.Source.ECOFLOW_ACCOUNT || source.powerOceanAssistancePaused() ->
                    "A configured, active EcoFlow account source is required."
                !source.powerOceanAssistedSettings().enabled -> "Temporary hourly mode requires Charger + EcoFlow assistance."
                monitor.lastSnapshot()?.externallyPowered != false -> "The charger is already powered; the normal schedule is active."
                monitor.state().phase != com.flossypickle.poweroutagemonitor.OutageEngine.Phase.POWERED ||
                    source.lastStatus()?.availability != com.flossypickle.poweroutagemonitor.integrations.power.GridAvailability.AVAILABLE ||
                    source.lastStatus()?.recoveryPending == true ->
                    "Wait for confirmed grid reconnection first. Rapid checks remain active while grid status is unknown or an outage is pending."
                else -> { source.setHourlyUntilChargerReturns(true); MonitoringService.refreshPowerOceanSchedule(context)
                    "EcoFlow will check every hour until the charger returns. A verified new outage or failed check resumes rapid checks. Use /ecoflow_auto to end this override. Detection of another outage while the charger stays off may take up to an hour." }
            }
            "ecoflow_auto" -> { source.setHourlyUntilChargerReturns(false); MonitoringService.refreshPowerOceanSchedule(context)
                "Temporary hourly checks ended. The configured normal/outage schedule is active." }
            "restart_monitoring" -> if (!monitor.settings().monitoringEnabled) "El monitoreo está detenido. Mandá /monitor_on primero."
                else { MonitoringService.reloadPowerSource(context)
                    "Reiniciando el monitoreo. No se pierde la configuración ni el historial. Usá /status para ver el estado." }
            "charger_on" -> {
                if (source.selectedSource() == PowerSourceStore.Source.ECOFLOW_ACCOUNT) source.setPowerOceanAssistedSettings(source.powerOceanAssistedSettings().copy(enabled = true))
                else source.select(PowerSourceStore.Source.ANDROID_CHARGER)
                MonitoringService.reloadPowerSource(context); "Vigilando el cargador. ${if (monitor.settings().monitoringEnabled) "Monitoreo activo." else "Monitoreo detenido; mandá /monitor_on."}"
            }
            "charger_off" -> {
                if (!source.powerOceanReadyToActivate() || source.powerOceanAssistancePaused())
                    "Charger watching was kept on. Configure and resume a verified EcoFlow source first; /monitor_off disables all power monitoring."
                else { source.setPowerOceanAssistedSettings(source.powerOceanAssistedSettings().copy(enabled = false))
                    source.select(PowerSourceStore.Source.ECOFLOW_ACCOUNT); MonitoringService.reloadPowerSource(context)
                    "Charger watching disabled. EcoFlow is the power source. Monitoring ${if (monitor.settings().monitoringEnabled) "active" else "inactive"}." }
            }
            "ecoflow_on" -> {
                if (!source.powerOceanReadyToActivate()) "EcoFlow must be configured and its grid profile confirmed in the app first."
                else { if (source.selectedSource() != PowerSourceStore.Source.ECOFLOW_ACCOUNT) {
                    source.setPowerOceanAssistedSettings(source.powerOceanAssistedSettings().copy(enabled = true))
                    source.select(PowerSourceStore.Source.ECOFLOW_ACCOUNT) }
                    source.setPowerOceanAssistancePaused(false); MonitoringService.reloadPowerSource(context)
                    "EcoFlow resumed using its configured check schedule. Monitoring ${if (monitor.settings().monitoringEnabled) "active" else "inactive"}." }
            }
            "ecoflow_off" -> { source.setPowerOceanAssistedSettings(source.powerOceanAssistedSettings().copy(enabled = true))
                source.setPowerOceanAssistancePaused(true); MonitoringService.reloadPowerSource(context)
                "EcoFlow paused. Charger watching remains enabled; /monitor_off disables all monitoring." }
            else -> "No conozco ese comando. Mandá /help."
        }
        if (command.name !in setOf("status", "help")) OperationalHistoryStore(context).recordRemoteCommand(command.name, monitor.settings().historyLimit)
        context.sendBroadcast(Intent(MonitoringCoordinator.ACTION_MONITOR_STATE_CHANGED).setPackage(context.packageName))
        return result
    }
    fun status(): String {
        val monitor = MonitorStore(context); val settings = monitor.settings(); val source = PowerSourceStore(context)
        val last = source.lastStatus(); val check = last?.check
        val snapshot = PowerSnapshot.from(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) ?: monitor.lastSnapshot()
        val now = System.currentTimeMillis()
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        return buildString {
            appendLine(settings.deviceName)
            appendLine("Monitoreo ${if (settings.monitoringEnabled) "activo" else "detenido"}")
            appendLine("Luz: ${if (!settings.monitoringEnabled) "sin monitorear" else if (source.selectedSource() != PowerSourceStore.Source.ANDROID_CHARGER && last?.availability == com.flossypickle.poweroutagemonitor.integrations.power.GridAvailability.UNKNOWN) "sin dato" else phaseText(monitor.state().phase)}")
            monitor.state().takeIf { settings.monitoringEnabled && it.phase == OutageEngine.Phase.OUTAGE }?.outageStartedEpochMs?.let {
                appendLine("Sin luz desde: ${time(it)} (${AlertMessageFactory.formatDuration(now - it)})")
            }
            appendLine("Cargador: ${when(snapshot?.externallyPowered){true -> "con corriente";false -> "sin corriente";else -> "sin dato"}} · Batería ${snapshot?.batteryPercent ?: "?"}%")
            appendLine("Internet: ${if (network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) "funciona" else "con problemas"} · ${when { network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"; network?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "datos del chip"; else -> "otra" }}")
            val healthcheck = HealthcheckStore(context)
            if (healthcheck.url() != null) appendLine("Última señal de vida: ${time(healthcheck.lastSuccessEpochMs())}")
            if (source.selectedSource() == PowerSourceStore.Source.ECOFLOW_ACCOUNT) {
                val assisted = source.powerOceanAssistedSettings()
                val failureStreak = source.powerOceanPoweredFailureStreak()
                appendLine("Charger watching: ${if (assisted.enabled) "on" else "off"} · EcoFlow: ${if(source.powerOceanAssistancePaused()) "paused" else "on"}")
                appendLine("Last check: ${time(check?.requestedAtEpochMs)} · ${check?.cycleState?.name?.lowercase() ?: "not checked"}")
                if (check?.active == true) appendLine("Check ongoing: ${SourceEvidencePresentation.progress(check, now)}")
                appendLine("Last device update: ${time(check?.liveReportAtEpochMs)}")
                appendLine("Updates: ${check?.deviceUpdates ?: 0} · Values: ${check?.dataHealth?.name?.lowercase()?.replace('_',' ') ?: "unknown"}")
                check?.observations?.filter { it.label in setOf("Reported grid code", "Meter 1 reading") }?.forEach {
                    appendLine("${it.label}: ${SourceEvidencePresentation.value(it)} · ${time(it.receivedAtEpochMs)} · ${SourceEvidencePresentation.age(it.receivedAtEpochMs, now)} · ${SourceEvidencePresentation.origin(it, check)}")
                }
                val homeBattery = check?.ecoFlowBattery ?: source.lastHomeBattery()
                appendLine("EcoFlow home battery: ${homeBattery?.let { "${it.percent}% · ${time(it.receivedAtEpochMs)} · ${SourceEvidencePresentation.age(it.receivedAtEpochMs, now)} · ${if (it.fromDevicePush) "device push" else "sampled reply"}" } ?: "not reported"}")
                appendLine("EcoFlow evidence: ${check?.let { SourceEvidencePresentation.qualification(it, now) } ?: "unavailable"}; packet receipt does not prove measurement time")
                if (check?.active != true) appendLine("Next check: ${when { !settings.monitoringEnabled -> "monitoring inactive"; source.powerOceanAssistancePaused() -> "paused"; else -> time(check?.nextCheckAtEpochMs) }}")
                appendLine("Check schedule: ${if (!assisted.enabled) "configured account schedule" else retryInterval(if (source.hourlyUntilChargerReturns()) 3600 else if (snapshot?.externallyPowered == false || failureStreak > 0 || source.assistedEcoFlowOutageStartedAt() > 0) assisted.outageSeconds else assisted.normalSeconds)}${if(assisted.enabled && source.hourlyUntilChargerReturns()) " · temporary until charger returns" else ""}")
                if (snapshot?.externallyPowered == true && failureStreak > 0) {
                    appendLine("EcoFlow retries: $failureStreak/${assisted.poweredFailureThreshold} failures · ${retryInterval(assisted.outageSeconds)}")
                }
                appendLine("${last?.detail.orEmpty()}")
            }
            if (AudibleAlarmCoordinator(context).isActive(monitor.state(), snapshot)) appendLine("Alarma sonando: /stop_sound la apaga")
            val remote = TelegramRemoteStore(context)
            append("Avisos de Telegram: ${if(remote.isQuiet()) "silenciados hasta ${time(remote.settings().quietUntilEpochMs)}" else "activos"}")
        }
    }
    private fun time(value: Long?) = value?.takeIf { it > 0 }?.let { AlertTime.format(it) } ?: "todavía no"
    private fun phaseText(phase: OutageEngine.Phase) = when (phase) {
        OutageEngine.Phase.WAITING -> "esperando corriente para empezar"
        OutageEngine.Phase.POWERED -> "hay luz"
        OutageEngine.Phase.PENDING_OUTAGE -> "verificando un posible corte"
        OutageEngine.Phase.OUTAGE -> "CORTE DE LUZ"
        OutageEngine.Phase.PENDING_RESTORE -> "verificando si volvió"
    }
    private fun retryInterval(seconds: Int) = when {
        seconds == 0 -> "manual checks only"
        seconds % 3600 == 0 -> "every ${seconds / 3600}h"
        seconds % 60 == 0 -> "every ${seconds / 60}m"
        else -> "every ${seconds}s"
    }
}
