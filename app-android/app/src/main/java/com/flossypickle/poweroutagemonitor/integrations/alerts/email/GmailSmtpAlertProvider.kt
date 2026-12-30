package com.flossypickle.poweroutagemonitor.integrations.alerts.email

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertProvider
import com.flossypickle.poweroutagemonitor.integrations.alerts.DeliveryResult

internal class GmailSmtpAlertProvider(
    private val account: String,
    private val appPassword: String,
    private val recipient: String,
    private val boardLink: String?,
    private val deviceName: String,
    private val client: GmailSmtpClient = GmailSmtpClient(deviceName),
    /** Runs the given send through the SIM; answers null when that route is not available. */
    private val overMobile: (((GmailSmtpClient) -> DeliveryResult) -> DeliveryResult?)? = null
) : AlertProvider {
    override val id = GmailSmtpConfigStore.PROVIDER_ID
    override val displayName = "Gmail · $recipient"

    override fun send(message: AlertMessage): DeliveryResult {
        val complete = withBoardLink(message, boardLink)
        val result = client.send(account, appPassword, recipient, complete)
        // Wifi connected but without internet: Android may keep using it, so ask for the SIM.
        if (overMobile == null || !gmailWasNeverReached(result)) return result
        return overMobile.invoke { mobileClient ->
            mobileClient.send(account, appPassword, recipient, complete)
        } ?: result
    }
}

/** Every mail says one thing and ends with the way to see the rest. */
internal fun withBoardLink(message: AlertMessage, boardLink: String?): AlertMessage =
    if (boardLink == null) message else message.copy(body = "${message.body}\n\nVer todos los cortes:\n$boardLink")
