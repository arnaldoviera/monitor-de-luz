package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.monitoring.PowerSnapshot
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.configuration.BackupCategory
import com.flossypickle.poweroutagemonitor.configuration.BackupDocument

@Composable
internal fun SetupWizardScreen(
    settings: MonitorStore.Settings,
    snapshot: PowerSnapshot?,
    onComplete: (String, Long, Long, MonitorStore.HelpLevel) -> Unit,
    onRestore: (BackupDocument, Set<BackupCategory>, Boolean) -> String?
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var showRestore by rememberSaveable { mutableStateOf(false) }
    var deviceName by rememberSaveable { mutableStateOf(settings.deviceName) }
    var outageDelay by rememberSaveable { mutableLongStateOf(settings.outageDelayMs) }
    var restoreDelay by rememberSaveable { mutableLongStateOf(settings.restoreDelayMs) }
    var helpLevel by rememberSaveable { mutableStateOf(settings.helpLevel) }
    var sawConnected by rememberSaveable { mutableStateOf(false) }
    var sawDisconnected by rememberSaveable { mutableStateOf(false) }
    var sawReconnected by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(snapshot?.externallyPowered) {
        when {
            snapshot?.externallyPowered == true && sawDisconnected -> sawReconnected = true
            snapshot?.externallyPowered == true -> sawConnected = true
            snapshot?.externallyPowered == false && sawConnected -> sawDisconnected = true
        }
    }
    val powerTestComplete = sawConnected && sawDisconnected && sawReconnected

    BackHandler(enabled = showRestore || step > 0) {
        if (showRestore) showRestore = false else step--
    }
    if (showRestore) {
        SetupRestoreScreen(
            settings = settings,
            onBack = { showRestore = false },
            onRestore = onRestore
        )
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("MONITOR DE LUZ", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("PASO ${step + 1} DE ${SETUP_STEPS.size}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                letterSpacing = 1.5.sp)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                when (step) {
                    0 -> WelcomeStep(helpLevel, onHelpLevelChange = { helpLevel = it })
                    1 -> SafetyStep(helpLevel)
                    2 -> DeviceStep(
                        deviceName = deviceName,
                        outageDelay = outageDelay,
                        restoreDelay = restoreDelay,
                        onDeviceNameChange = { if (it.length <= 50) deviceName = it },
                        onOutageDelayChange = { outageDelay = it },
                        onRestoreDelayChange = { restoreDelay = it }
                    )
                    3 -> PowerDetectionStep(
                        snapshot = snapshot,
                        sawConnected = sawConnected,
                        sawDisconnected = sawDisconnected,
                        sawReconnected = sawReconnected
                    )
                    else -> ReadyStep(helpLevel, deviceName, outageDelay, restoreDelay,
                        powerTestComplete)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }) {
                        Text("Atrás")
                    }
                }
                Button(
                    onClick = {
                        if (step < SETUP_STEPS.lastIndex) step++
                        else onComplete(deviceName, outageDelay, restoreDelay, helpLevel)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = step != 2 || deviceName.isNotBlank()
                ) {
                    Text(when {
                        step == SETUP_STEPS.lastIndex -> "Empezar"
                        step == POWER_TEST_STEP && !powerTestComplete -> "Saltear"
                        else -> "Seguir"
                    })
                }
            }
            }
        }
    }
}

@Composable
private fun SetupRestoreScreen(
    settings: MonitorStore.Settings,
    onBack: () -> Unit,
    onRestore: (BackupDocument, Set<BackupCategory>, Boolean) -> String?
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            TextButton(onClick = onBack) { Text("‹ Setup") }
            Text("Restore your monitor", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Have a .fpgrid backup? Unlock it here before setting up this phone again. " +
                    "Select App settings to recover your completed setup. Monitoring stays off " +
                    "unless you explicitly choose to resume it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DataBackupSettingsContent(
                settings = settings,
                onRestore = onRestore,
                panel = BackupPanel.RESTORE
            )
        }
    }
}

@Composable
private fun PowerDetectionStep(
    snapshot: PowerSnapshot?,
    sawConnected: Boolean,
    sawDisconnected: Boolean,
    sawReconnected: Boolean
) {
    val instruction = when {
        !sawConnected -> "Enchufá el cargador."
        !sawDisconnected -> "Ahora desenchufalo."
        !sawReconnected -> "Volvé a enchufarlo."
        else -> "Funciona."
    }
    WizardHeading(
        "Probá el cargador",
        "No registra un corte ni manda mails."
    )
    WizardCard {
        Text(
            if (snapshot?.externallyPowered == true) "CON CORRIENTE"
            else if (snapshot?.externallyPowered == false) "A BATERÍA"
            else "ESPERANDO",
            color = if (snapshot?.externallyPowered == true) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Text(instruction, style = MaterialTheme.typography.titleMedium)
        snapshot?.batteryPercent?.let { percent ->
            Text("Batería $percent%", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    WizardCard {
        TestCheck("Enchufado", sawConnected)
        TestCheck("Desenchufado", sawDisconnected)
        TestCheck("Enchufado otra vez", sawReconnected)
    }
    if (!sawReconnected) {
        Text(
            "Si ahora no podés desenchufarlo, tocá \"Saltear\".",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun TestCheck(label: String, complete: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label)
        Text(
            if (complete) "DONE" else "WAITING",
            color = if (complete) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun WelcomeStep(
    helpLevel: MonitorStore.HelpLevel,
    onHelpLevelChange: (MonitorStore.HelpLevel) -> Unit
) {
    WizardHeading("Este teléfono avisa si se corta la luz",
        "Dejalo siempre enchufado: cuando el cargador se queda sin corriente, es un corte.")
    WizardCard {
        Text("Cómo funciona", fontWeight = FontWeight.SemiBold)
        Text("1. Enchufá el cargador.")
        Text("2. Si se queda sin corriente, confirma el corte.")
        Text("3. Manda un mail a quienes elijas.")
        Text("Si la batería llega a 100% y deja de cargar, no lo toma como corte.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
    WizardCard {
        Text("¿Querés ayuda para configurar?", fontWeight = FontWeight.SemiBold)
        SetupHelpOption(
            selected = helpLevel == MonitorStore.HelpLevel.GUIDED,
            title = "Con ayuda (recomendado)",
            explanation = "Muestra los pasos y las explicaciones.",
            onClick = { onHelpLevelChange(MonitorStore.HelpLevel.GUIDED) }
        )
        SetupHelpOption(
            selected = helpLevel == MonitorStore.HelpLevel.EXPERIENCED,
            title = "Sin ayuda",
            explanation = "Muestra solo lo necesario.",
            onClick = { onHelpLevelChange(MonitorStore.HelpLevel.EXPERIENCED) }
        )
        Text(
            "You can change this later under Settings › Help & guidance.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SafetyStep(helpLevel: MonitorStore.HelpLevel) {
    WizardHeading("Revisá el teléfono",
        "Va a quedar enchufado mucho tiempo sin nadie cerca.")
    WizardCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Text("Batería", fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onErrorContainer)
        Text("No uses un teléfono con la batería hinchada, caliente o dañada. Apoyalo en una superficie dura y ventilada.",
            color = MaterialTheme.colorScheme.onErrorContainer)
    }
    WizardCard {
        Text("Vas a ver siempre una notificación: indica que el monitor está activo.")
        if (helpLevel == MonitorStore.HelpLevel.GUIDED) {
            Text("Al terminar, revisá el diagnóstico: muestra si Android limita la app.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        } else {
            Text("Al terminar, revisá el diagnóstico.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SetupHelpOption(
    selected: Boolean,
    title: String,
    explanation: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f).padding(top = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                explanation,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun DeviceStep(
    deviceName: String,
    outageDelay: Long,
    restoreDelay: Long,
    onDeviceNameChange: (String) -> Unit,
    onOutageDelayChange: (Long) -> Unit,
    onRestoreDelayChange: (Long) -> Unit
) {
    WizardHeading("Nombre y tiempos",
        "Los valores sugeridos evitan avisos por microcortes.")
    WizardCard {
        OutlinedTextField(
            value = deviceName,
            onValueChange = onDeviceNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Nombre") },
            singleLine = true
        )
        Text("Confirmar el corte después de", fontWeight = FontWeight.Medium)
        WizardDelayOptions(OUTAGE_SETUP_DELAYS, outageDelay, onOutageDelayChange)
        Text("Confirmar la vuelta después de", fontWeight = FontWeight.Medium)
        WizardDelayOptions(RESTORE_SETUP_DELAYS, restoreDelay, onRestoreDelayChange)
    }
}

@Composable
private fun ReadyStep(
    helpLevel: MonitorStore.HelpLevel,
    deviceName: String,
    outageDelay: Long,
    restoreDelay: Long,
    powerTestComplete: Boolean
) {
    WizardHeading("Listo para empezar",
        "Si Android pide permiso para notificar, aceptalo.")
    WizardCard {
        SummaryRow("Nombre", deviceName.trim())
        SummaryRow("Confirma el corte", setupDelayLabel(outageDelay))
        SummaryRow("Confirma la vuelta", setupDelayLabel(restoreDelay))
        SummaryRow("Avisa cuando vuelve", "Sí")
        SummaryRow("Prueba del cargador", if (powerTestComplete) "Hecha" else "Pendiente")
    }
    WizardCard {
        Text("Después", fontWeight = FontWeight.SemiBold)
        Text(if (helpLevel.isGuided) {
            "Dejá el cargador enchufado, configurá los mails en Ajustes y mandá una prueba."
        } else {
            "Dejá el cargador enchufado, configurá los mails en Ajustes y mandá una prueba."
        },
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Todo se puede cambiar en Ajustes.",
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WizardHeading(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WizardCard(
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)) {
        Column(Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
    }
}

@Composable
private fun WizardDelayOptions(
    options: List<Pair<Long, String>>,
    selected: Long,
    onSelect: (Long) -> Unit
) {
    options.forEach { (value, label) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected == value, onClick = { onSelect(value) })
            Text(label)
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

private fun setupDelayLabel(value: Long): String =
    (OUTAGE_SETUP_DELAYS + RESTORE_SETUP_DELAYS).firstOrNull { it.first == value }?.second
        ?: "${value / 1_000} segundos"

private const val POWER_TEST_STEP = 3
private val SETUP_STEPS = listOf("Inicio", "Batería", "Nombre", "Prueba", "Listo")
private val OUTAGE_SETUP_DELAYS = listOf(
    30_000L to "30 segundos",
    60_000L to "1 minuto (recomendado)",
    120_000L to "2 minutos"
)
private val RESTORE_SETUP_DELAYS = listOf(
    10_000L to "10 segundos",
    30_000L to "30 segundos (recomendado)",
    60_000L to "1 minuto"
)
