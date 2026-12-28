package com.flossypickle.poweroutagemonitor.guidance

import java.util.Locale

internal data class DeviceGuidance(
    val title: String,
    val summary: String,
    val steps: List<String>
) {
    companion object {
        fun forManufacturer(manufacturer: String): DeviceGuidance {
            val name = manufacturer.trim().ifEmpty { "Android" }
                .replaceFirstChar { it.titlecase(Locale.getDefault()) }
            return DeviceGuidance(
                title = "Para que no se detenga",
                summary = "Teléfono $name. Android puede cerrar apps que quedan mucho tiempo abiertas.",
                steps = listOf(
                    "Permití la notificación \"Monitor de luz\".",
                    "Sacá la app del ahorro de batería.",
                    "Si el teléfono pide permiso de inicio automático, dáselo.",
                    "Reiniciá una vez y fijate acá que el monitoreo esté en marcha."
                )
            )
        }
    }
}
