package com.flossypickle.poweroutagemonitor.monitoring

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Brings monitoring back if Android closes the app. While the service is alive every event pushes
 * the alarm forward; if the process dies, the alarm survives and starts the service again.
 */
internal class MonitoringWatchdog(context: Context) {
    private val context = context.applicationContext
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val pendingIntent by lazy {
        PendingIntent.getBroadcast(
            this.context,
            REQUEST_CODE,
            Intent(this.context, MonitoringWatchdogReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun arm(nowEpochMs: Long = System.currentTimeMillis()) {
        val at = nowEpochMs + INTERVAL_MS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
                return
            } catch (_: SecurityException) { /* Access may have been revoked since the check. */ }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
    }

    fun cancel() = alarmManager.cancel(pendingIntent)

    private companion object {
        const val REQUEST_CODE = 4129
        const val INTERVAL_MS = 10 * 60_000L
    }
}

/** Starting the service reconciles power at once, so an outage that began meanwhile is noticed. */
internal class MonitoringWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        runCatching { MonitoringService.handleScheduledAlert(context) }.onFailure {
            Log.e("MonitoringWatchdog", "Unable to resume monitoring", it)
            MonitoringWatchdog(context).arm()
        }
    }
}
