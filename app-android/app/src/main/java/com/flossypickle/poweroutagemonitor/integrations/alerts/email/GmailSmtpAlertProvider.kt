package com.flossypickle.poweroutagemonitor.integrations.alerts.email

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertProvider
import com.flossypickle.poweroutagemonitor.integrations.alerts.DeliveryResult

internal class GmailSmtpAlertProvider(
    private val account: String,
    private val appPassword: String,
    private val recipient: String,
    private val boardLink: String?,
    deviceName: String,
    private val client: GmailSmtpClient = GmailSmtpClient(deviceName)
) : AlertProvider {
    override val id = GmailSmtpConfigStore.PROVIDER_ID
    override val displayName = "Gmail · $recipient"

    override fun send(message: AlertMessage): DeliveryResult =
        client.send(account, appPassword, recipient, withBoardLink(message, boardLink))
}

/** Every mail says one thing and ends with the way to see the rest. */
internal fun withBoardLink(message: AlertMessage, boardLink: String?): AlertMessage =
    if (boardLink == null) message else message.copy(body = "${message.body}\n\nVer todos los cortes:\n$boardLink")
