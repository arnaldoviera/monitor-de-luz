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
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckStore
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetMonitor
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
    InternetCheckSection()
}

/** Home internet and SIM data checks: off until the owner turns them on. */
@Composable
private fun InternetCheckSection() {
    val context = LocalContext.current
    val store = remember { InternetCheckStore(context) }
    var enabled by remember { mutableStateOf(store.enabled()) }
    var shortTimes by remember { mutableStateOf(store.shortTimes()) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { delay(2_000); refresh++ }
    }
    val now = remember(refresh) { System.currentTimeMillis() }
    val wifi = remember(refresh, enabled) { store.link(InternetCheckStore.Kind.WIFI) }
    val sim = remember(refresh, enabled) { store.link(InternetCheckStore.Kind.SIM) }
    val stable = remember(refresh, enabled) { store.stableSinceEpochMs() }
    val manualRunning = remember(refresh) { store.manualRunning(now) }
    val manualAt = remember(refresh) { store.manualAtEpochMs() }
    fun save(newEnabled: Boolean, newShortTimes: Boolean) {
        store.saveSettings(newEnabled, newShortTimes)
        enabled = newEnabled
        shortTimes = newShortTimes
        MonitoringService.refreshScheduledAlerts(context)
    }
    ExpandableSettingsSection("Internet y chip", if (enabled) "Activo" else "Apagado") {
        Text(
            "Mientras hay luz, prueba cada 30 minutos si el wifi de la casa tiene internet y cada 4 horas " +
                "si el chip puede mandar avisos. Te avisa por mail cuando algo falla dos veces seguidas " +
                "y cuando vuelve. El chip gasta muy pocos datos en cada prueba.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp
        )
        SettingSwitch(
            title = "Vigilar internet y chip",
            explanation = "Funciona con el Monitoreo encendido.",
            checked = enabled,
            onCheckedChange = { save(it, shortTimes) }
        )
        if (enabled) {
            SettingSwitch(
                title = "Tiempos cortos de prueba",
                explanation = "Todo diez veces más rápido, para probar en casa: wifi cada 3 minutos y chip cada 24. Apagalo al terminar.",
                checked = shortTimes,
                onCheckedChange = { save(true, it) }
            )
            SettingText("Internet de la casa", linkStatus(wifi, now))
            SettingText("Datos del chip", linkStatus(sim, now))
            if (stable == null) Text(
                "En pausa: espera a que la luz esté estable.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp
            )
        }
        CompactActions {
            Button(enabled = !manualRunning, onClick = { InternetMonitor(context).probeNow(); refresh++ }) {
                Text(if (manualRunning) "Probando…" else "Probar ahora")
            }
        }
        if (!manualRunning && manualAt != null) {
            SettingText("Prueba de las ${AlertTime.short(manualAt, now)}",
                "Wifi: ${resultText(store.manualResult(InternetCheckStore.Kind.WIFI), wifi = true)}\n" +
                    "Chip: ${resultText(store.manualResult(InternetCheckStore.Kind.SIM), wifi = false)}")
        }
    }
}

private fun linkStatus(link: InternetCheckPolicy.Link, nowEpochMs: Long): String {
    val last = link.lastProbeAtEpochMs ?: return "Todavía sin probar"
    val at = AlertTime.short(last, nowEpochMs)
    return when (link.phase) {
        InternetCheckPolicy.Phase.HEALTHY -> "Bien · $at"
        InternetCheckPolicy.Phase.SUSPECT -> "Falló una prueba, reintentando · $at"
        InternetCheckPolicy.Phase.DOWN ->
            "Caído desde ${AlertTime.short(link.downSinceEpochMs ?: last, nowEpochMs)}"
    }
}

private fun resultText(result: InternetCheckPolicy.Result?, wifi: Boolean): String = when (result) {
    null -> "sin dato"
    InternetCheckPolicy.Result.OK -> "funciona"
    InternetCheckPolicy.Result.PORTAL ->
        if (wifi) "muestra una página del proveedor" else "sin datos: puede faltar saldo"
    InternetCheckPolicy.Result.NO_INTERNET -> "conectado, sin internet"
    InternetCheckPolicy.Result.NO_NETWORK -> if (wifi) "no está conectado" else "sin señal de datos"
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
