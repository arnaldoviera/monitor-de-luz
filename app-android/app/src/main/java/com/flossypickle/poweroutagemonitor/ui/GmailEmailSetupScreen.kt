package com.flossypickle.poweroutagemonitor.ui

import androidx.compose.foundation.BorderStroke
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertDeliveryCoordinator
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.DeliveryResult
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.GmailSmtpClient
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.GmailSmtpConfigStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.GmailSmtpProtocol
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.withBoardLink
import com.flossypickle.poweroutagemonitor.integrations.board.OutageBoardPolicy
import com.flossypickle.poweroutagemonitor.integrations.board.OutageBoardStore
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.ResendEmailProtocol
import com.flossypickle.poweroutagemonitor.storage.MonitorStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
internal fun GmailEmailSetupScreen(
    deviceName: String,
    helpLevel: MonitorStore.HelpLevel,
    padding: PaddingValues,
    onConfigurationChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember(context) { GmailSmtpConfigStore(context) }
    val client = remember(deviceName) { GmailSmtpClient(deviceName) }
    val scope = rememberCoroutineScope()
    val drafts: ScreenDraftViewModel = viewModel(key = "gmail-setup-drafts")
    var config by remember { mutableStateOf(store.config()) }
    var account by drafts.state("account", config.account)
    var appPasswordInput by drafts.state("password", "")
    var recipientText by drafts.state("recipients", config.recipients.joinToString("\n"))
    var enabled by drafts.state("enabled", config.enabled)
    var feedback by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val setupSteps = listOf("Preparar la cuenta de Google", "Cuenta que envía", "Quién recibe", "Guardar y probar")
    var setupStep by drafts.state("setup-step", if (config.hasAppPassword) setupSteps.lastIndex else 0)
    val setupScroll = rememberScrollState()
    LaunchedEffect(setupStep) { setupScroll.scrollTo(0) }

    fun passwordForOperation() = appPasswordInput.takeIf(String::isNotBlank) ?: store.appPassword()
    fun runAsync(operation: suspend () -> Unit) {
        if (loading) return
        scope.launch {
            loading = true
            feedback = null
            try { operation() } finally { loading = false }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(setupScroll)
            .padding(horizontal = 20.dp, vertical = 14.dp).widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹ Volver") }
        Text("Mails", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold)
        SetupGuidanceCaption(helpLevel)
        Text(
            "Los avisos salen de una cuenta de Gmail.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SetupFlowHeader(setupSteps, setupStep, helpLevel.isGuided, loading) { setupStep = it }
        SetupFlowSection(0, setupStep, helpLevel.isGuided, "Preparar la cuenta de Google") {
        SectionTitle("Preparación")
        GmailCard {
            if (helpLevel.isGuided) {
                Text("1. Entrá a la cuenta de Google que va a mandar los avisos.")
                Text("2. Activá la verificación en dos pasos.")
                Text("3. Creá una contraseña de aplicación.")
                Text("4. Pegá acá esa contraseña de 16 letras, no la de tu cuenta.")
                Text("5. Cargá quién recibe, activá los avisos, guardá y probá.")
            } else {
                Text("Creá una contraseña de aplicación de Google y cargala acá.")
            }
            CompactActions {
                OutlinedButton({
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/signinoptions/two-step-verification"))) }
                        .onFailure { feedback = "No hay navegador para abrir la cuenta de Google." }
                }, modifier = Modifier) { Text("Abrir verificación en dos pasos") }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APP_PASSWORDS_URL)))
                        }.onFailure { feedback = "No hay navegador para abrir la cuenta de Google." }
                    },
                    modifier = Modifier
                ) { Text("Abrir contraseñas de aplicación") }
            }
            if (helpLevel.isGuided) {
                Text(
                    "Si Google no te deja crearla, revisá que la verificación en dos pasos esté activada.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }
        }

        SetupFlowSection(1, setupStep, helpLevel.isGuided, "Cuenta que envía") {
        SectionTitle("Cuenta")
        GmailCard {
            OutlinedTextField(
                value = account,
                onValueChange = { if (it.length <= 254) account = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Mail de la cuenta") },
                supportingText = { Text("Ejemplo: monitor@gmail.com") },
                singleLine = true,
                enabled = !loading
            )
            PrivatePasswordField(
                value = appPasswordInput,
                onChange = { appPasswordInput = it },
                label = if (config.hasAppPassword) {
                        "Contraseña nueva (vacío: no cambia)"
                    } else "Contraseña de aplicación (16 letras)",
                enabled = !loading,
                maxLength = 32
            )
            if (config.hasAppPassword) {
                Text(
                    "Contraseña guardada y cifrada.",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }
        }
        }

        SetupFlowSection(2, setupStep, helpLevel.isGuided, "Quién recibe") {
        SectionTitle("Quién recibe")
        GmailCard {
            OutlinedTextField(
                value = recipientText,
                onValueChange = { recipientText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Direcciones de mail") },
                supportingText = { Text("Una por línea") },
                minLines = 3,
                enabled = !loading
            )
            Text(
                "Cada persona recibe su propio mail.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        }

        SetupFlowSection(3, setupStep, helpLevel.isGuided, "Guardar y probar") {
        SectionTitle("Activación")
        GmailCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mandar avisos por mail", fontWeight = FontWeight.Medium)
                    Text(
                        "A todas las direcciones guardadas.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(checked = enabled, onCheckedChange = { enabled = it }, enabled = !loading)
            }
            CompactActions {
                Button(
                    onClick = {
                        runAsync {
                            val validation = validateGmailInputs(account, recipientText)
                            if (validation.error != null) {
                                feedback = validation.error
                                return@runAsync
                            }
                            if (appPasswordInput.isNotBlank() &&
                                !GmailSmtpProtocol.isValidAppPassword(appPasswordInput)) {
                                feedback = "La contraseña de aplicación tiene 16 letras."
                                return@runAsync
                            }
                            val requestedEnabled = enabled
                            withContext(Dispatchers.IO) {
                                store.save(appPasswordInput, enabled, account, validation.recipients)
                            }
                            config = withContext(Dispatchers.IO) { store.config() }
                            withContext(Dispatchers.IO) {
                                AlertDeliveryCoordinator(context).materializePending()
                            }
                            onConfigurationChanged()
                            enabled = config.enabled
                            appPasswordInput = ""
                            feedback = if (requestedEnabled && !config.enabled) {
                                "Guardado, pero falta la cuenta, la contraseña o quién recibe."
                            } else "Guardado."
                        }
                    },
                    modifier = Modifier,
                    enabled = !loading
                ) { Text("Guardar") }
                OutlinedButton(
                    onClick = {
                        runAsync {
                            val validation = validateGmailInputs(account, recipientText)
                            val password = withContext(Dispatchers.IO) { passwordForOperation() }
                            if (validation.error != null) {
                                feedback = validation.error
                                return@runAsync
                            }
                            if (password == null || !GmailSmtpProtocol.isValidAppPassword(password)) {
                                feedback = "Primero cargá la contraseña de aplicación."
                                return@runAsync
                            }
                            val message = AlertMessage(
                                eventId = "gmail-test-${UUID.randomUUID()}",
                                kind = AlertKind.TEST,
                                title = "PRUEBA · $deviceName: los mails funcionan",
                                body = "Es una prueba, no hubo ningún corte."
                            )
                            val boardLink = OutageBoardPolicy.viewLink(OutageBoardStore(context).link())
                            val results = withContext(Dispatchers.IO) {
                                validation.recipients.map { recipient ->
                                    client.send(account.trim(), password, recipient, withBoardLink(message, boardLink))
                                }
                            }
                            val sent = results.count { it is DeliveryResult.Sent }
                            val failure = results.firstOrNull { it !is DeliveryResult.Sent }
                            feedback = if (sent == results.size) {
                                "Mails de prueba enviados: $sent."
                            } else {
                                "Enviados: $sent de ${results.size}. ${gmailFailureText(failure)}"
                            }
                        }
                    },
                    modifier = Modifier,
                    enabled = !loading
                ) { Text("Mandar prueba") }
            }
        }

        if (loading) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        }
        feedback?.let {
            GmailCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                Text(it, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        }
        SetupFlowFooter(setupSteps, setupStep, helpLevel.isGuided, loading, { setupStep = it }, onBack, finishEnabled = config.hasAppPassword && appPasswordInput.isBlank() && enabled == config.enabled && account.trim() == config.account && validateGmailInputs(account, recipientText).recipients == config.recipients, nextEnabled = when (setupStep) { 1 -> GmailSmtpProtocol.isValidAccount(account.trim()) && (config.hasAppPassword || GmailSmtpProtocol.isValidAppPassword(appPasswordInput)); 2 -> validateGmailInputs(account, recipientText).error == null; else -> true })

        ExpandableSettingsSection("Borrar la cuenta", "Quita el mail de este teléfono") {
        SectionTitle("Seguridad")
        GmailCard {
            Text(
                "La contraseña queda cifrada en el teléfono. La podés anular cuando quieras desde la cuenta de Google.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            if (!confirmRemove) {
                TextButton(onClick = { confirmRemove = true }, enabled = !loading) {
                    Text("Borrar la configuración", color = MaterialTheme.colorScheme.error)
                }
            } else {
                Text("Borra la cuenta, la contraseña y las direcciones.",
                    color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactActions {
                        Button(onClick = {
                            runAsync {
                                withContext(Dispatchers.IO) { store.clear() }
                                config = store.config()
                                enabled = false
                                account = ""
                                appPasswordInput = ""
                                recipientText = ""
                                confirmRemove = false
                                feedback = "Configuración borrada."
                                onConfigurationChanged()
                            }
                        }) { Text("Borrar") }
                        TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") }
                    }
                }
            }
        }
        }
    }
}

private data class GmailInputValidation(val recipients: List<String>, val error: String?)

private fun validateGmailInputs(account: String, recipientText: String): GmailInputValidation {
    if (!GmailSmtpProtocol.isValidAccount(account.trim())) {
        return GmailInputValidation(emptyList(), "El mail de la cuenta no es válido.")
    }
    val entries = recipientText.split('\n', ',', ';').map(String::trim).filter(String::isNotEmpty)
    if (entries.isEmpty()) return GmailInputValidation(emptyList(), "Cargá al menos una dirección.")
    val invalid = entries.firstOrNull { !ResendEmailProtocol.isValidEmailAddress(it) }
    if (invalid != null) return GmailInputValidation(emptyList(), "Esta dirección no es válida: $invalid")
    return GmailInputValidation(entries.distinctBy { it.lowercase() }, null)
}

@Composable
private fun SectionTitle(value: String) {
    Text(value, style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun GmailCard(
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

private fun gmailFailureText(result: DeliveryResult?): String = when (result) {
    is DeliveryResult.RetryableFailure -> result.reason
    is DeliveryResult.PermanentFailure -> result.reason
    else -> "Error desconocido"
}

private const val APP_PASSWORDS_URL = "https://myaccount.google.com/apppasswords"
