package com.flossypickle.poweroutagemonitor.integrations.internet

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessageFactory
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertTime
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Event
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result
import java.util.TimeZone

/** Short mails in the same voice as the power ones. One episode keeps one id, so nothing repeats. */
internal object InternetAlertFactory {
    fun wifiDown(deviceName: String, event: Event.Down, nowEpochMs: Long, zone: TimeZone = TimeZone.getDefault()) =
        AlertMessage(
            eventId = "internet-${event.sinceEpochMs}",
            kind = AlertKind.INTERNET_DOWN,
            title = "$deviceName: se cayó internet",
            body = "Desde las ${AlertTime.short(event.sinceEpochMs, nowEpochMs, zone)}. " + when (event.reason) {
                Result.PORTAL -> "El wifi muestra una página del proveedor en lugar de internet."
                Result.NO_NETWORK -> "El celular no está conectado al wifi."
                else -> "El wifi está conectado, pero no hay internet."
            } + "\nHay luz. Vuelvo a avisar cuando internet se restablezca."
        )

    fun wifiRestored(deviceName: String, event: Event.Restored, zone: TimeZone = TimeZone.getDefault()) =
        AlertMessage(
            eventId = "internet-${event.downSinceEpochMs}",
            kind = AlertKind.INTERNET_RESTORED,
            title = "$deviceName: volvió internet",
            body = "${AlertTime.short(event.restoredAtEpochMs, event.restoredAtEpochMs, zone)}. Estuvo caído " +
                "${AlertMessageFactory.formatDuration(event.restoredAtEpochMs - event.downSinceEpochMs)}."
        )

    fun wifiSummary(deviceName: String, event: Event.Down, downsInLastDay: Int) = AlertMessage(
        eventId = "internet-resumen-${event.sinceEpochMs}",
        kind = AlertKind.INTERNET_DOWN,
        title = "$deviceName: internet se cayó $downsInLastDay veces en 24 horas",
        body = "Para no llenarte de mails, dejo de avisar cada caída hasta que pase un día más tranquilo. " +
            "Sigo probando cada media hora."
    )

    fun simDown(deviceName: String, event: Event.Down, nowEpochMs: Long, zone: TimeZone = TimeZone.getDefault()) =
        AlertMessage(
            eventId = "chip-${event.sinceEpochMs}",
            kind = AlertKind.SIM_DOWN,
            title = if (event.reason == Result.PORTAL) "$deviceName: el chip no tiene datos"
            else "$deviceName: el chip no tiene señal de datos",
            body = "Desde las ${AlertTime.short(event.sinceEpochMs, nowEpochMs, zone)}. " +
                (if (event.reason == Result.PORTAL) "La compañía no lo deja navegar: puede faltar saldo o haber vencido el pack."
                else "No logra conectarse por la red móvil.") +
                "\nSi se corta el wifi, los avisos no van a salir hasta que el chip vuelva a navegar."
        )

    fun simRestored(deviceName: String, event: Event.Restored, zone: TimeZone = TimeZone.getDefault()) =
        AlertMessage(
            eventId = "chip-${event.downSinceEpochMs}",
            kind = AlertKind.SIM_RESTORED,
            title = "$deviceName: el chip volvió a navegar",
            body = "${AlertTime.short(event.restoredAtEpochMs, event.restoredAtEpochMs, zone)}. Estuvo sin datos " +
                "${AlertMessageFactory.formatDuration(event.restoredAtEpochMs - event.downSinceEpochMs)}."
        )
}
