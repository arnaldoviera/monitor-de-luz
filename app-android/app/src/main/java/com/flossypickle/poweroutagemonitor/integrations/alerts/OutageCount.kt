package com.flossypickle.poweroutagemonitor.integrations.alerts

import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore

/** One line that tells how serious the last day was, without opening the board. */
internal object OutageCount {
    private const val DAY_MS = 24 * 60 * 60_000L

    /** The outage the message is about. [restoredAtEpochMs] is null while there is no power. */
    data class Current(val lostAtEpochMs: Long, val restoredAtEpochMs: Long?)

    /**
     * Counts confirmed outages, not brief interruptions, because only the former send messages.
     * An outage that began earlier counts, but only its minutes inside the last 24 hours.
     */
    fun lastDay(history: List<EventHistoryStore.Record>, current: Current?, nowEpochMs: Long): String {
        val from = nowEpochMs - DAY_MS
        val intervals = history
            .filter { it.kind == EventHistoryStore.KIND_CONFIRMED_OUTAGE }
            // The current outage may already be stored when the message is a retry.
            .filter { it.powerLostAtEpochMs != current?.lostAtEpochMs }
            .map { it.powerLostAtEpochMs to it.restoredAtEpochMs } +
            listOfNotNull(current?.let { it.lostAtEpochMs to (it.restoredAtEpochMs ?: nowEpochMs) })
        val inside = intervals.filter { (lost, restored) -> restored > from && lost <= nowEpochMs }
        if (inside.isEmpty()) return "Últimas 24 h: sin cortes."

        val total = inside.sumOf { (lost, restored) ->
            (minOf(restored, nowEpochMs) - maxOf(lost, from)).coerceAtLeast(0)
        }
        val count = when {
            inside.size == 1 -> "1 corte"
            current != null -> "${inside.size} cortes con este"
            else -> "${inside.size} cortes"
        }
        return "Últimas 24 h: $count, ${minutes(total)} sin luz."
    }

    private fun minutes(durationMs: Long): String {
        val total = (durationMs + 30_000L) / 60_000L
        return when {
            total < 1 -> "menos de 1 min"
            total < 60 -> "$total min"
            total % 60 == 0L -> "${total / 60} h"
            else -> "${total / 60} h ${total % 60} min"
        }
    }
}
