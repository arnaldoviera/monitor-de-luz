package com.flossypickle.poweroutagemonitor.integrations

import android.content.Context
import android.os.PowerManager

/** Runs one short network job off the main thread while keeping the CPU awake, with a hard limit. */
internal fun runAwake(context: Context, name: String, maximumMs: Long = 90_000L, block: () -> Unit) {
    val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:$name")
        .apply { setReferenceCounted(false); acquire(maximumMs) }
    Thread({
        try {
            block()
        } catch (_: InterruptedException) {
            // Process shutdown; the next periodic tick tries again.
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }, name).apply { isDaemon = true; start() }
}
