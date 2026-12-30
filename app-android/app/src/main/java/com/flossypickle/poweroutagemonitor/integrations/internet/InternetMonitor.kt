package com.flossypickle.poweroutagemonitor.integrations.internet

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.flossypickle.poweroutagemonitor.OutageEngine
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertDeliveryCoordinator
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Announcement
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Event
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckStore.Kind
import com.flossypickle.poweroutagemonitor.integrations.runAwake
import com.flossypickle.poweroutagemonitor.monitoring.MonitoringService
import com.flossypickle.poweroutagemonitor.storage.MonitorStore

/**
 * Watches the home internet and the SIM's data while there is power. Driven only by the
 * foreground monitoring service, like the life signal and the board.
 */
internal class InternetMonitor(context: Context) {
    private val context = context.applicationContext
    private val store = InternetCheckStore(context)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val pendingIntent by lazy {
        PendingIntent.getBroadcast(
            this.context,
            REQUEST_CODE,
            Intent(this.context, InternetCheckReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Safe to call on every service event: starts only what is due and re-arms the alarm. */
    fun tick(nowEpochMs: Long = System.currentTimeMillis()) {
        val monitor = MonitorStore(context)
        if (!store.enabled() || !monitor.settings().monitoringEnabled) {
            cancel()
            return
        }
        val powered = monitor.state().phase == OutageEngine.Phase.POWERED
        val toStart = mutableListOf<Pair<Kind, Long>>()
        var nextAt: Long? = null
        synchronized(lock) {
            val bootEpochMs = nowEpochMs - SystemClock.elapsedRealtime()
            val stable = InternetCheckPolicy.stableSince(store.stableSinceEpochMs(), powered, nowEpochMs, bootEpochMs)
            store.saveStableSince(stable)
            Kind.values().forEach { kind ->
                val link = store.link(kind)
                if (stable == null) {
                    store.saveLink(kind, InternetCheckPolicy.onPowerUnstable(link))
                    return@forEach
                }
                val due = InternetCheckPolicy.nextProbeAt(link, rules(kind), stable, nowEpochMs) ?: return@forEach
                val wakeAt = when {
                    !InternetCheckPolicy.canStart(link, nowEpochMs) ->
                        (link.probeStartedAtEpochMs ?: nowEpochMs) + InternetCheckPolicy.PROBE_TIMEOUT_MS
                    due <= nowEpochMs -> {
                        store.saveLink(kind, link.copy(probeStartedAtEpochMs = nowEpochMs))
                        toStart += kind to stable
                        nowEpochMs + InternetCheckPolicy.PROBE_TIMEOUT_MS
                    }
                    else -> due
                }
                nextAt = minOf(nextAt ?: wakeAt, wakeAt)
            }
        }
        val wakeAt = nextAt
        if (wakeAt == null) cancel() else schedule(maxOf(wakeAt, nowEpochMs + MINIMUM_ALARM_DELAY_MS))
        toStart.forEach { (kind, stable) -> probeInBackground(kind, stable) }
    }

    fun cancel() = alarmManager.cancel(pendingIntent)

    /** Shows what both networks answer right now, without touching the cycle or sending mails. */
    fun probeNow() {
        val now = System.currentTimeMillis()
        if (store.manualRunning(now)) return
        store.startManual(now)
        runAwake(context, "internet-manual", MANUAL_AWAKE_MS) {
            val probe = NetworkProbe(context)
            val wifi = runCatching { probe.wifi() }.getOrNull() ?: Result.NO_NETWORK
            val sim = runCatching { probe.sim() }.getOrNull() ?: Result.NO_NETWORK
            store.saveManual(wifi, sim, System.currentTimeMillis())
        }
    }

    private fun rules(kind: Kind): InternetCheckPolicy.Rules {
        val rules = if (kind == Kind.WIFI) InternetCheckPolicy.WIFI else InternetCheckPolicy.SIM
        return if (store.shortTimes()) rules.faster(SHORT_TIMES_DIVISOR) else rules
    }

    private fun probeInBackground(kind: Kind, stableAtStart: Long) {
        runAwake(context, "internet-${kind.key}") { probe(kind, stableAtStart) }
    }

    private fun probe(kind: Kind, stableAtStart: Long) {
        val probe = NetworkProbe(context)
        val result = runCatching { if (kind == Kind.WIFI) probe.wifi() else probe.sim() }.getOrNull()
        val message = finish(kind, result, stableAtStart, System.currentTimeMillis())
        if (message != null) {
            val alerts = AlertDeliveryCoordinator(context)
            if (alerts.persistForEnabledProviders(message)) alerts.materializePending()
        }
        // Re-arms the alarm for the retry or the next routine check. Done here and not through
        // the service, because Android may refuse to start it again from the background.
        runCatching { tick() }
    }

    /** Records the result unless power changed meanwhile; returns the mail to send, if any. */
    private fun finish(kind: Kind, result: Result?, stableAtStart: Long, nowEpochMs: Long): AlertMessage? =
        synchronized(lock) {
            if (!store.enabled()) return@synchronized null
            val link = store.link(kind)
            if (store.stableSinceEpochMs() != stableAtStart) {
                // Power was cut during the probe: the result says nothing about the line.
                store.saveLink(kind, link.copy(probeStartedAtEpochMs = null))
                return@synchronized null
            }
            if (result == null) {
                // Android would not let the app ask for that network: wait for the next turn.
                store.saveLink(kind, link.copy(probeStartedAtEpochMs = null, lastProbeAtEpochMs = nowEpochMs))
                return@synchronized null
            }
            val outcome = InternetCheckPolicy.apply(link, rules(kind), result, nowEpochMs)
            store.saveLink(kind, outcome.link)
            val deviceName = MonitorStore(context).settings().deviceName
            when (val event = outcome.event) {
                null -> null
                is Event.Down -> if (kind == Kind.SIM) {
                    InternetAlertFactory.simDown(deviceName, event, nowEpochMs)
                } else {
                    val downs = InternetCheckPolicy.recentDowns(store.wifiDowns() + event.sinceEpochMs, nowEpochMs)
                    store.saveWifiDowns(downs)
                    when (InternetCheckPolicy.announceDown(downs.size)) {
                        Announcement.NORMAL -> InternetAlertFactory.wifiDown(deviceName, event, nowEpochMs)
                        Announcement.SUMMARY -> InternetAlertFactory.wifiSummary(deviceName, event, downs.size)
                        Announcement.SILENT -> null
                    }
                }
                is Event.Restored -> if (kind == Kind.SIM) {
                    InternetAlertFactory.simRestored(deviceName, event)
                } else {
                    val downs = InternetCheckPolicy.recentDowns(store.wifiDowns(), nowEpochMs)
                    if (InternetCheckPolicy.announceRestored(downs.size)) {
                        InternetAlertFactory.wifiRestored(deviceName, event)
                    } else null
                }
            }
        }

    private fun schedule(atEpochMs: Long) {
        alarmManager.cancel(pendingIntent)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pendingIntent)
                return
            } catch (_: SecurityException) { /* Access may have been revoked since the check. */ }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pendingIntent)
    }

    private companion object {
        val lock = Any()
        const val REQUEST_CODE = 4124
        const val SHORT_TIMES_DIVISOR = 10L
        const val MINIMUM_ALARM_DELAY_MS = 5_000L
        const val MANUAL_AWAKE_MS = 120_000L
    }
}

/** Own alarm, so the two, five and ten minute waits are met while the phone sleeps. */
internal class InternetCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        MonitoringService.handleScheduledAlert(context)
    }
}
