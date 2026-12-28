package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertTime
import com.flossypickle.poweroutagemonitor.integrations.board.OutageBoardPolicy
import com.flossypickle.poweroutagemonitor.integrations.board.OutageBoardStore
import com.flossypickle.poweroutagemonitor.integrations.healthcheck.HealthcheckPolicy
import com.flossypickle.poweroutagemonitor.integrations.healthcheck.HealthcheckStore
import com.flossypickle.poweroutagemonitor.monitoring.MonitoringService
import kotlinx.coroutines.delay

/** Optional outgoing signals: "the monitor is alive" and the copy of the outage history. */
@Composable
internal fun RemoteSignalsSettingsContent() {
    val context = LocalContext.current
    val healthcheck = remember { HealthcheckStore(context) }
    val board = remember { OutageBoardStore(context) }

    RemoteSignalSection(
        title = "Señal de vida",
        explanation = "Cada 10 minutos avisa a Healthchecks.io que el monitor funciona. Si el teléfono se apaga o se queda sin internet, Healthchecks.io te avisa.",
        fieldLabel = "Dirección de Healthchecks.io",
        invalidMessage = "Tiene que ser como https://hc-ping.com/ seguido del código del control",
        saved = healthcheck::url,
        normalize = HealthcheckPolicy::normalizeUrl,
        save = { healthcheck.saveUrl(it); MonitoringService.refreshScheduledAlerts(context) },
        lastSuccess = healthcheck::lastSuccessEpochMs,
        lastError = healthcheck::lastError
    )
    RemoteSignalSection(
        title = "Tablero de cortes",
        explanation = "Copia cada corte y cada vuelta de la luz a tu planilla de Google, para verlos con filtro de fechas.",
        fieldLabel = "Enlace del tablero para el teléfono",
        invalidMessage = "Copiá el enlace completo que empieza con https://script.google.com/macros/s/ y termina con la clave",
        saved = board::link,
        normalize = OutageBoardPolicy::normalizeLink,
        save = { board.saveLink(it); MonitoringService.refreshScheduledAlerts(context) },
        lastSuccess = board::lastSuccessEpochMs,
        lastError = board::lastError
    )
}

@Composable
private fun RemoteSignalSection(
    title: String,
    explanation: String,
    fieldLabel: String,
    invalidMessage: String,
    saved: () -> String?,
    normalize: (String) -> String?,
    save: (String?) -> Unit,
    lastSuccess: () -> Long?,
    lastError: () -> String?
) {
    var current by remember { mutableStateOf(saved()) }
    var draft by remember { mutableStateOf(current.orEmpty()) }
    var success by remember { mutableStateOf(lastSuccess()) }
    var error by remember { mutableStateOf(lastError()) }
    LaunchedEffect(Unit) {
        while (true) { success = lastSuccess(); error = lastError(); delay(2_000) }
    }
    val normalized = normalize(draft)
    ExpandableSettingsSection(title, if (current == null) "Sin configurar" else "Activo") {
        Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 400) draft = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(fieldLabel) },
            isError = draft.isNotBlank() && normalized == null,
            supportingText = { if (draft.isNotBlank() && normalized == null) Text(invalidMessage) },
            singleLine = true
        )
        CompactActions {
            Button(
                enabled = normalized != null && normalized != current,
                onClick = {
                    normalized?.let { save(it); current = it; draft = it; success = null; error = null }
                }
            ) { Text("Guardar") }
            if (current != null) TextButton(onClick = {
                save(null); current = null; draft = ""; success = null; error = null
            }) { Text("Quitar") }
        }
        if (current != null) {
            SettingText("Último envío correcto", success?.let { AlertTime.format(it) } ?: "todavía ninguno")
            error?.let { SaveConfirmation(it, isError = true) }
        }
    }
}
