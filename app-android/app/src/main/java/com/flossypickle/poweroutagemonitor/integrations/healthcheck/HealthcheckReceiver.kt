package com.flossypickle.poweroutagemonitor.integrations.healthcheck

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.flossypickle.poweroutagemonitor.monitoring.MonitoringService

/** Wakes the monitoring service, which reconciles power and then sends the due life signal. */
internal class HealthcheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        MonitoringService.handleScheduledAlert(context)
    }
}
