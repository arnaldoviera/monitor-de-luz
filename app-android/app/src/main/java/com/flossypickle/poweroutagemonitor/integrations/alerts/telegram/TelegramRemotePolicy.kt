package com.flossypickle.poweroutagemonitor.integrations.alerts.telegram

/** Authorization and replay rules are independent of Telegram networking and Android. */
internal object TelegramRemotePolicy {
    data class Message(val updateId: Long, val chatId: String, val senderId: String,
        val privateChat: Boolean, val senderIsBot: Boolean, val forwarded: Boolean,
        val sentAtEpochMs: Long, val text: String)
    data class Command(val name: String, val argument: String)
    fun authorize(message: Message, trusted: Set<String>, enabledAt: Long,
        now: Long, nextOffset: Long): Command? {
        if (message.updateId < nextOffset || !message.privateChat || message.senderIsBot ||
            message.forwarded || message.chatId !in trusted || message.chatId != message.senderId ||
            message.chatId.toLongOrNull()?.let { it > 0 } != true ||
            message.sentAtEpochMs < enabledAt ||
            message.text.length !in 1..200) return null
        val parts = message.text.trim().split(Regex("\\s+"), limit = 2)
        val name = parts.first().substringBefore('@').lowercase()
        if (!name.startsWith('/') || name.drop(1) !in commands.map { it.first }) return null
        // Informational requests remain useful after a networking delay; controls stay short-lived.
        val lifetime = if (name in setOf("/status", "/help")) 24 * 60 * 60_000L else 300_000L
        if (now - message.sentAtEpochMs !in -30_000..lifetime) return null
        return Command(name.drop(1), parts.getOrElse(1) { "" })
    }
    val commands = listOf(
        "status" to "Ver si hay luz, batería y conexión",
        "check_ecoflow" to "EcoFlow: revisar ahora",
        "ecoflow_hourly" to "EcoFlow: revisar cada hora",
        "ecoflow_auto" to "EcoFlow: volver a la revisión normal",
        "restart_monitoring" to "Reiniciar el monitoreo sin perder datos",
        "stop_sound" to "Apagar la alarma sonora actual",
        "quiet" to "Silenciar avisos de Telegram por un rato",
        "unquiet" to "Reanudar avisos de Telegram",
        "monitor_on" to "Activar el monitoreo",
        "monitor_off" to "Detener el monitoreo (no avisa cortes)",
        "charger_on" to "Vigilar el cargador",
        "charger_off" to "EcoFlow: usarlo sin el cargador",
        "ecoflow_on" to "EcoFlow: reanudar",
        "ecoflow_off" to "EcoFlow: pausar",
        "help" to "Ver los comandos"
    )
}
