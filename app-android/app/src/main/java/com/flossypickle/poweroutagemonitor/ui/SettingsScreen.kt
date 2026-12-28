package com.flossypickle.poweroutagemonitor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.GmailSmtpConfigStore
import com.flossypickle.poweroutagemonitor.audible.AudibleAlarmStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.BatteryLowAlertPolicy
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.ScheduledAlertStore

internal enum class SettingsSection(val title: String) {
    HOME("Ajustes"),
    MONITORING("Monitoreo"),
    MESSAGES("Avisos"),
    PERSONAL("Teléfono"),
    SUPPORT("Ayuda"),
    AUDIBLE("Alarma sonora"),
    BATTERY_ALERTS("Batería baja"),
    SCHEDULED_UPDATES("Tablero y avisos periódicos"),
    DEVICE("Nombre"),
    OUTAGE("Corte"),
    RESTORATION("Vuelta de la luz"),
    APPEARANCE("Tema"),
    RELIABILITY("Segundo plano"),
    HISTORY("Historial"),
    SAFETY("Cuidados y privacidad"),
    ABOUT("Acerca de")
}

@Composable
internal fun SettingsScreen(
    settings: MonitorStore.Settings,
    padding: PaddingValues,
    onSettingsChange: (Long, Long, Boolean, String) -> Unit,
    onHistoryLimitChange: (Int) -> Unit,
    onThemeModeChange: (MonitorStore.ThemeMode) -> Unit,
    onBatteryLowAlertChange: (Boolean, Int) -> Unit,
    scheduledAlertSettings: ScheduledAlertStore.Settings,
    onScheduledAlertSettingsChange: (ScheduledAlertStore.Settings) -> Unit,
    audibleSettings: AudibleAlarmStore.Settings,
    onAudibleSettingsChange: (AudibleAlarmStore.Settings) -> Unit,
    audibleAlarmActive: Boolean,
    exactAlarmAccessGranted: Boolean,
    onDismissAudibleAlarm: () -> Unit,
    onTestAudibleAlarm: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTestMode: () -> Unit,
    onOpenEmail: () -> Unit,
    requestedSection: SettingsSection? = null,
    onSectionOpened: () -> Unit = {},
    onDirectBack: (() -> Unit)? = null
) {
    var section by rememberSaveable { mutableStateOf(SettingsSection.HOME) }
    LaunchedEffect(requestedSection) {
        requestedSection?.let { section = it; onSectionOpened() }
    }

    BackHandler(enabled = section != SettingsSection.HOME) {
        if (onDirectBack != null) onDirectBack() else section = parentSection(section)
    }
    val context = LocalContext.current
    val gmailConfig = GmailSmtpConfigStore(context).config()
    SettingsPage(
        title = section.title,
        resetScrollKey = section.name,
        padding = padding,
        backTitle = if (onDirectBack != null) "Inicio" else parentSection(section).title,
        onBack = onDirectBack ?: if (section == SettingsSection.HOME) null else {
            { section = parentSection(section) }
        }
    ) {
        when (section) {
            SettingsSection.HOME -> {
                SettingsCategoryCard("Avisos", "Mails y alarma sonora") { section = SettingsSection.MESSAGES }
                SettingsCategoryCard("Monitoreo", "Tiempos, batería y tablero") { section = SettingsSection.MONITORING }
                SettingsCategoryCard("Historial", "Cuántos cortes guardar") { section = SettingsSection.HISTORY }
                SettingsCategoryCard("Teléfono", "Nombre y tema") { section = SettingsSection.PERSONAL }
                SettingsCategoryCard("Ayuda", "Diagnóstico y prueba de avisos") { section = SettingsSection.SUPPORT }
            }
            SettingsSection.MONITORING -> {
                SettingsCategoryCard("Corte", "Se confirma a los ${formatCustomDelay(settings.outageDelayMs)}") {
                    section = SettingsSection.OUTAGE
                }
                SettingsCategoryCard("Vuelta de la luz", "Se confirma a los ${formatCustomDelay(settings.restoreDelayMs)}") {
                    section = SettingsSection.RESTORATION
                }
                SettingsCategoryCard(
                    "Batería baja",
                    if (settings.batteryLowAlertEnabled) {
                        "Avisa al ${BatteryLowAlertPolicy.levels(settings.batteryLowAlertThreshold).joinToString(", ")}% durante un corte"
                    } else "Apagado"
                ) { section = SettingsSection.BATTERY_ALERTS }
                SettingsCategoryCard("Tablero y avisos periódicos", "Enlace del tablero, señal de vida y recordatorios") {
                    section = SettingsSection.SCHEDULED_UPDATES
                }
                SettingsCategoryCard("Segundo plano", "Arranque y ahorro de batería") {
                    section = SettingsSection.RELIABILITY
                }
            }
            SettingsSection.MESSAGES -> {
                SettingsCategoryCard(
                    "Mails",
                    when {
                        gmailConfig.enabled -> "Activados para ${gmailConfig.recipients.size}"
                        gmailConfig.hasAppPassword -> "Apagados"
                        else -> "Sin configurar"
                    }
                ) { onOpenEmail() }
                SettingsCategoryCard(
                    "Alarma sonora",
                    if (audibleSettings.enabled) {
                        "Se repite cada ${formatCustomDelay(audibleSettings.repeatIntervalMs)}"
                    } else "Apagada"
                ) { section = SettingsSection.AUDIBLE }
            }
            SettingsSection.PERSONAL -> {
                SettingsCategoryCard("Nombre", settings.deviceName) { section = SettingsSection.DEVICE }
                SettingsCategoryCard("Tema", themeLabel(settings.themeMode)) { section = SettingsSection.APPEARANCE }
            }
            SettingsSection.SUPPORT -> {
                SettingsCategoryCard("Diagnóstico", "Cómo está el monitor") { onOpenDiagnostics() }
                SettingsCategoryCard("Prueba de avisos", "Mandar un mail de prueba") { onOpenTestMode() }
                SettingsCategoryCard("Cuidados y privacidad", "Batería y datos") { section = SettingsSection.SAFETY }
                SettingsCategoryCard("Acerca de", "Versión y licencia") { section = SettingsSection.ABOUT }
            }

            SettingsSection.AUDIBLE -> AudibleAlarmSettingsContent(
                audibleSettings = audibleSettings,
                audibleAlarmActive = audibleAlarmActive,
                exactAlarmAccessGranted = exactAlarmAccessGranted,
                onAudibleSettingsChange = onAudibleSettingsChange,
                onDismissAudibleAlarm = onDismissAudibleAlarm,
                onTestAudibleAlarm = onTestAudibleAlarm
            )
            SettingsSection.BATTERY_ALERTS -> BatteryAlertSettingsContent(
                settings = settings,
                onChange = onBatteryLowAlertChange
            )
            SettingsSection.SCHEDULED_UPDATES -> {
                RemoteSignalsSettingsContent()
                ScheduledUpdatesSettingsContent(
                    settings = scheduledAlertSettings,
                    onChange = onScheduledAlertSettingsChange
                )
            }

            SettingsSection.DEVICE -> DeviceSettingsContent(
                settings = settings,
                onSave = onSettingsChange
            )

            SettingsSection.OUTAGE -> OutageTimingSettingsContent(
                settings = settings,
                onSave = onSettingsChange
            )

            SettingsSection.RESTORATION -> RestorationSettingsContent(
                settings = settings,
                onSave = onSettingsChange
            )

            SettingsSection.APPEARANCE -> AppearanceSettingsContent(
                settings = settings,
                onThemeModeChange = onThemeModeChange
            )

            SettingsSection.RELIABILITY -> ReliabilitySettingsContent(onOpenDiagnostics)

            SettingsSection.HISTORY -> HistorySettingsContent(
                settings = settings,
                onHistoryLimitChange = onHistoryLimitChange,
                onClearHistory = onClearHistory
            )

            SettingsSection.SAFETY -> SafetyPrivacySettingsContent()

            SettingsSection.ABOUT -> AboutSettingsContent()
        }
    }
}

private fun parentSection(section: SettingsSection): SettingsSection = when (section) {
    SettingsSection.OUTAGE, SettingsSection.RESTORATION, SettingsSection.BATTERY_ALERTS,
    SettingsSection.SCHEDULED_UPDATES, SettingsSection.RELIABILITY -> SettingsSection.MONITORING
    SettingsSection.AUDIBLE -> SettingsSection.MESSAGES
    SettingsSection.DEVICE, SettingsSection.APPEARANCE -> SettingsSection.PERSONAL
    SettingsSection.SAFETY, SettingsSection.ABOUT -> SettingsSection.SUPPORT
    else -> SettingsSection.HOME
}

@Composable
private fun SettingsPage(
    title: String,
    resetScrollKey: String,
    padding: PaddingValues,
    backTitle: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(resetScrollKey) { scrollState.scrollTo(0) }
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (onBack != null) TextButton(onClick = onBack) { Text("‹ $backTitle") }
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}
