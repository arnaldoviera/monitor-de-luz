package com.flossypickle.poweroutagemonitor.integrations.alerts

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Argentine date formats for every message, whatever language the phone is set to. */
internal object AlertTime {
    fun format(epochMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
        render("dd/MM/yyyy HH:mm", epochMs, zone)

    /** "12:46 h" on the same day as [nowEpochMs]; "26/12, 23:50 h" otherwise. */
    fun short(epochMs: Long, nowEpochMs: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val sameDay = render("yyyyMMdd", epochMs, zone) == render("yyyyMMdd", nowEpochMs, zone)
        return render(if (sameDay) "HH:mm 'h'" else "dd/MM, HH:mm 'h'", epochMs, zone)
    }

    private fun render(pattern: String, epochMs: Long, zone: TimeZone): String =
        SimpleDateFormat(pattern, Locale.forLanguageTag("es-AR"))
            .apply { timeZone = zone }
            .format(Date(epochMs))
}
