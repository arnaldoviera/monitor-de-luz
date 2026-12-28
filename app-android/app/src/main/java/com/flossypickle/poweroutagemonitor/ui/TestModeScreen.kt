package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessageFactory

private enum class SimulationStage { READY, OUTAGE, BATTERY_LOW, RESTORED }

@Composable
internal fun TestModeScreen(
    settings: MonitorStore.Settings,
    padding: PaddingValues,
    onSendTestAlert: (AlertMessage) -> Boolean,
    onBack: () -> Unit
) {
    var stage by rememberSaveable { mutableStateOf(SimulationStage.READY) }
    var lostAt by rememberSaveable { mutableLongStateOf(0L) }
    var restoredAt by rememberSaveable { mutableLongStateOf(0L) }
    var batteryLowAt by rememberSaveable { mutableLongStateOf(0L) }
    var deliveryFeedback by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp).widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹ Ajustes") }
        Text("Prueba de avisos", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold)

        TestCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Text("PRUEBA", fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer, letterSpacing = 2.sp)
            Text("No cambia el monitoreo ni el historial. El mail sale solo si tocás \"Mandar\".",
                color = MaterialTheme.colorScheme.onPrimaryContainer)
        }

        Text("Elegí el aviso", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
        TestCard {
            CompactActions {
                Button(
                    onClick = {
                        lostAt = System.currentTimeMillis()
                        restoredAt = 0L
                        stage = SimulationStage.OUTAGE
                        deliveryFeedback = null
                    },
                    modifier = Modifier
                ) { Text("Corte de luz") }
                OutlinedButton(
                    onClick = {
                        batteryLowAt = System.currentTimeMillis()
                        stage = SimulationStage.BATTERY_LOW
                        deliveryFeedback = null
                    },
                    enabled = stage == SimulationStage.OUTAGE,
                    modifier = Modifier
                ) { Text("Batería baja") }
                OutlinedButton(
                    onClick = {
                        restoredAt = System.currentTimeMillis()
                        stage = SimulationStage.RESTORED
                        deliveryFeedback = null
                    },
                    enabled = stage == SimulationStage.OUTAGE || stage == SimulationStage.BATTERY_LOW,
                    modifier = Modifier
                ) { Text("Volvió la luz") }
            }
            Text("Elegir un aviso solo lo muestra abajo.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }

        Text("Así llega", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
        TestCard {
            when (stage) {
                SimulationStage.READY -> Text("Todavía no elegiste ninguno.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                SimulationStage.OUTAGE -> AlertPreview(AlertMessageFactory.testOutage(settings, lostAt))
                SimulationStage.BATTERY_LOW -> AlertPreview(
                    AlertMessageFactory.testBatteryLow(settings, batteryLowAt)
                )
                SimulationStage.RESTORED -> AlertPreview(
                    AlertMessageFactory.testRestored(settings, lostAt, restoredAt)
                )
            }
        }

        if (stage != SimulationStage.READY) {
            val message = when (stage) {
                SimulationStage.OUTAGE -> AlertMessageFactory.testOutage(settings, lostAt)
                SimulationStage.BATTERY_LOW -> AlertMessageFactory.testBatteryLow(
                    settings,
                    batteryLowAt
                )
                SimulationStage.RESTORED -> AlertMessageFactory.testRestored(settings, lostAt, restoredAt)
                SimulationStage.READY -> null
            }
            Button(
                onClick = {
                    deliveryFeedback = if (message != null && onSendTestAlert(message)) {
                        "Mail de prueba en camino."
                    } else {
                        "Primero configurá los mails en Ajustes."
                    }
                },
                modifier = Modifier
            ) { Text("Mandar") }
            deliveryFeedback?.let {
                TestCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(it, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }

        if (stage != SimulationStage.READY) {
            OutlinedButton(
                onClick = {
                    stage = SimulationStage.READY
                    lostAt = 0L
                    restoredAt = 0L
                    batteryLowAt = 0L
                    deliveryFeedback = null
                },
                modifier = Modifier
            ) { Text("Empezar de nuevo") }
        }
    }
}

@Composable
private fun TestCard(
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun AlertPreview(message: AlertMessage) {
    Text("${message.title}\n\n${message.body}", style = MaterialTheme.typography.bodyLarge)
}
