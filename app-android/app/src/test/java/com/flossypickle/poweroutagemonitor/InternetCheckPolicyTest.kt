package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.DeliveryResult
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.gmailWasNeverReached
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetAlertFactory
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Announcement
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Event
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Link
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Phase
import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result
import com.flossypickle.poweroutagemonitor.integrations.internet.ProbeClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class InternetCheckPolicyTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val t0 = 1_000 * hour
    private val wifi = InternetCheckPolicy.WIFI
    private val sim = InternetCheckPolicy.SIM
    private val utc = TimeZone.getTimeZone("UTC")

    private fun fail(link: Link, result: Result, at: Long, rules: InternetCheckPolicy.Rules = wifi) =
        InternetCheckPolicy.apply(link, rules, result, at)

    @Test fun `nothing is probed until power has been steady for ten minutes`() {
        assertNull(InternetCheckPolicy.nextProbeAt(Link(), wifi, null, t0))
        assertEquals(t0 + 10 * minute, InternetCheckPolicy.nextProbeAt(Link(), wifi, t0, t0))
        assertEquals(t0 + 10 * minute, InternetCheckPolicy.nextProbeAt(Link(), wifi, t0, t0 + 9 * minute))
    }

    @Test fun `a brief interruption restarts the wait`() {
        val stable = InternetCheckPolicy.stableSince(t0, powered = true, nowEpochMs = t0 + 5 * minute, bootEpochMs = 0)
        assertEquals(t0, stable)
        assertNull(InternetCheckPolicy.stableSince(stable, powered = false, nowEpochMs = t0 + 6 * minute, bootEpochMs = 0))
        val again = InternetCheckPolicy.stableSince(null, powered = true, nowEpochMs = t0 + 7 * minute, bootEpochMs = 0)
        assertEquals(t0 + 7 * minute, again)
        assertEquals(t0 + 17 * minute, InternetCheckPolicy.nextProbeAt(Link(), wifi, again, t0 + 7 * minute))
    }

    @Test fun `a reboot restarts the wait but clock jitter does not`() {
        assertEquals(t0 + hour, InternetCheckPolicy.stableSince(t0, true, t0 + 2 * hour, bootEpochMs = t0 + hour))
        assertEquals(t0, InternetCheckPolicy.stableSince(t0, true, t0 + hour, bootEpochMs = t0 + 5))
        // A saved time in the future means the clock went back: start over from now.
        assertEquals(t0, InternetCheckPolicy.stableSince(t0 + hour, true, t0, bootEpochMs = 0))
    }

    @Test fun `routine wifi check runs every thirty minutes and again once power settles`() {
        val healthy = Link(lastProbeAtEpochMs = t0 + 10 * minute, lastResult = Result.OK)
        assertEquals(t0 + 40 * minute, InternetCheckPolicy.nextProbeAt(healthy, wifi, t0, t0 + 11 * minute))
        // Power came back later: probe ten minutes after that, not at the old rhythm.
        val returned = t0 + 20 * minute
        assertEquals(returned + 10 * minute, InternetCheckPolicy.nextProbeAt(healthy, wifi, returned, returned))
    }

    @Test fun `the sim keeps its four hour rhythm when power returns`() {
        val healthy = Link(lastProbeAtEpochMs = t0, lastResult = Result.OK)
        val returned = t0 + hour
        assertEquals(t0 + 4 * hour, InternetCheckPolicy.nextProbeAt(healthy, sim, returned, returned))
        // But never inside the ten minute wait.
        val late = t0 + 4 * hour - minute
        assertEquals(late + 10 * minute, InternetCheckPolicy.nextProbeAt(healthy, sim, late, late))
    }

    @Test fun `one failure does not alert and is retried after two minutes`() {
        val first = fail(Link(), Result.NO_INTERNET, t0)
        assertNull(first.event)
        assertEquals(Phase.SUSPECT, first.link.phase)
        assertEquals(t0 + 2 * minute, InternetCheckPolicy.nextProbeAt(first.link, wifi, t0 - hour, t0))
    }

    @Test fun `two failures alert once and later failures stay quiet`() {
        val first = fail(Link(), Result.NO_INTERNET, t0)
        val second = fail(first.link, Result.NO_INTERNET, t0 + 2 * minute)
        assertEquals(Event.Down(Result.NO_INTERNET, t0), second.event)
        assertEquals(Phase.DOWN, second.link.phase)
        val third = fail(second.link, Result.NO_INTERNET, t0 + 32 * minute)
        assertNull(third.event)
        assertEquals(Phase.DOWN, third.link.phase)
        assertEquals(t0 + 62 * minute, InternetCheckPolicy.nextProbeAt(third.link, wifi, t0 - hour, t0 + 33 * minute))
    }

    @Test fun `a success after one failure clears it without any mail`() {
        val first = fail(Link(), Result.PORTAL, t0)
        val ok = InternetCheckPolicy.apply(first.link, wifi, Result.OK, t0 + 2 * minute)
        assertNull(ok.event)
        assertEquals(Link(lastProbeAtEpochMs = t0 + 2 * minute, lastResult = Result.OK), ok.link)
    }

    @Test fun `coming back reports when it went down`() {
        val down = fail(fail(Link(), Result.NO_INTERNET, t0).link, Result.NO_INTERNET, t0 + 2 * minute).link
        val back = InternetCheckPolicy.apply(down, wifi, Result.OK, t0 + 47 * minute)
        assertEquals(Event.Restored(t0, t0 + 47 * minute), back.event)
        assertEquals(Phase.HEALTHY, back.link.phase)
        assertEquals(0, back.link.failures)
    }

    @Test fun `a power cut in the middle of a cycle discards the unconfirmed failure`() {
        val suspect = fail(Link(), Result.NO_INTERNET, t0).link.copy(probeStartedAtEpochMs = t0 + minute)
        val cleared = InternetCheckPolicy.onPowerUnstable(suspect)
        assertEquals(Phase.HEALTHY, cleared.phase)
        assertEquals(0, cleared.failures)
        assertNull(cleared.downSinceEpochMs)
        assertNull(cleared.probeStartedAtEpochMs)
        // The next failure starts a new count: still no mail.
        assertNull(fail(cleared, Result.NO_INTERNET, t0 + hour).event)
    }

    @Test fun `a confirmed outage survives a power cut so its return is still announced`() {
        val down = fail(fail(Link(), Result.NO_INTERNET, t0).link, Result.NO_INTERNET, t0 + 2 * minute).link
        val kept = InternetCheckPolicy.onPowerUnstable(down)
        assertEquals(down, kept)
        assertNull(InternetCheckPolicy.nextProbeAt(kept, wifi, null, t0 + hour))
    }

    @Test fun `a probe in flight blocks a second one until it times out`() {
        val running = Link(probeStartedAtEpochMs = t0)
        assertFalse(InternetCheckPolicy.canStart(running, t0 + minute))
        assertTrue(InternetCheckPolicy.canStart(running, t0 + InternetCheckPolicy.PROBE_TIMEOUT_MS))
        assertTrue(InternetCheckPolicy.canStart(running, t0 - hour))
        assertTrue(InternetCheckPolicy.canStart(Link(), t0))
    }

    @Test fun `a clock set back does not stall the checks`() {
        val healthy = Link(lastProbeAtEpochMs = t0 + 5 * hour, lastResult = Result.OK)
        assertEquals(t0 + 10 * minute, InternetCheckPolicy.nextProbeAt(healthy, wifi, t0, t0 + 10 * minute))
    }

    @Test fun `sim top-up page alerts after one retry`() {
        val first = fail(Link(), Result.PORTAL, t0, sim)
        assertNull(first.event)
        assertEquals(t0 + 2 * minute, InternetCheckPolicy.nextProbeAt(first.link, sim, t0 - hour, t0))
        val second = fail(first.link, Result.PORTAL, t0 + 2 * minute, sim)
        assertEquals(Event.Down(Result.PORTAL, t0), second.event)
    }

    @Test fun `sim without signal needs three failures spread over twenty minutes`() {
        val first = fail(Link(), Result.NO_NETWORK, t0, sim)
        assertEquals(t0 + 10 * minute, InternetCheckPolicy.nextProbeAt(first.link, sim, t0 - hour, t0))
        val second = fail(first.link, Result.NO_NETWORK, t0 + 10 * minute, sim)
        assertNull(second.event)
        val third = fail(second.link, Result.NO_NETWORK, t0 + 20 * minute, sim)
        assertEquals(Event.Down(Result.NO_NETWORK, t0), third.event)
        assertEquals(t0 + 50 * minute, InternetCheckPolicy.nextProbeAt(third.link, sim, t0 - hour, t0 + 21 * minute))
    }

    @Test fun `more than three outages in a day send one summary and then silence`() {
        assertEquals(Announcement.NORMAL, InternetCheckPolicy.announceDown(1))
        assertEquals(Announcement.NORMAL, InternetCheckPolicy.announceDown(3))
        assertEquals(Announcement.SUMMARY, InternetCheckPolicy.announceDown(4))
        assertEquals(Announcement.SILENT, InternetCheckPolicy.announceDown(5))
        assertTrue(InternetCheckPolicy.announceRestored(3))
        assertFalse(InternetCheckPolicy.announceRestored(4))
        val downs = listOf(t0 - 25 * hour, t0 - 23 * hour, t0 - hour, t0 + hour)
        assertEquals(listOf(t0 - 23 * hour, t0 - hour), InternetCheckPolicy.recentDowns(downs, t0))
    }

    @Test fun `short test times keep the number of failures needed`() {
        val fast = wifi.faster(10)
        assertEquals(minute, fast.stablePowerMs)
        assertEquals(3 * minute, fast.routineMs)
        assertEquals(wifi.otherFailures, fast.otherFailures)
        assertEquals(t0 + minute, InternetCheckPolicy.nextProbeAt(Link(), fast, t0, t0))
    }

    @Test fun `classifier reads the plain and the secure destination`() {
        assertEquals(Result.OK, ProbeClassifier.plain(204))
        assertEquals(Result.PORTAL, ProbeClassifier.plain(200))
        assertEquals(Result.PORTAL, ProbeClassifier.plain(302))
        assertEquals(Result.NO_INTERNET, ProbeClassifier.plain(null))
        assertEquals(204, ProbeClassifier.statusOf("HTTP/1.1 204 No Content"))
        assertEquals(302, ProbeClassifier.statusOf("HTTP/1.0 302 Found\r"))
        assertEquals(200, ProbeClassifier.statusOf("HTTP/2 200"))
        assertNull(ProbeClassifier.statusOf("<html>"))
        assertNull(ProbeClassifier.statusOf(null))
        assertEquals(Result.OK, ProbeClassifier.secure(200, "fl=1\nh=www.cloudflare.com\nip=1.2.3.4"))
        assertEquals(Result.PORTAL, ProbeClassifier.secure(200, "<html>Recargá tu línea</html>"))
        assertEquals(Result.PORTAL, ProbeClassifier.secure(403, null))
        assertEquals(Result.NO_INTERNET, ProbeClassifier.secure(null, null))
    }

    @Test fun `wifi is down only when every destination fails`() {
        assertEquals(Result.OK, ProbeClassifier.wifi(listOf(Result.NO_INTERNET, Result.OK)))
        assertEquals(Result.PORTAL, ProbeClassifier.wifi(listOf(Result.PORTAL, Result.NO_INTERNET)))
        assertEquals(Result.NO_INTERNET, ProbeClassifier.wifi(listOf(Result.NO_INTERNET, Result.NO_INTERNET)))
        assertEquals(Result.NO_NETWORK, ProbeClassifier.wifi(emptyList()))
    }

    @Test fun `sim counts as working only when the mail server answers`() {
        assertEquals(Result.OK, ProbeClassifier.sim(Result.OK, mailServerReached = true))
        assertEquals(Result.OK, ProbeClassifier.sim(Result.NO_INTERNET, mailServerReached = true))
        // Carriers that let the web test through without credit still block the mail server.
        assertEquals(Result.PORTAL, ProbeClassifier.sim(Result.OK, mailServerReached = false))
        assertEquals(Result.PORTAL, ProbeClassifier.sim(Result.PORTAL, mailServerReached = false))
        assertEquals(Result.NO_INTERNET, ProbeClassifier.sim(Result.NO_INTERNET, mailServerReached = false))
    }

    @Test fun `only a mail that never reached Gmail is retried through the sim`() {
        assertTrue(gmailWasNeverReached(DeliveryResult.RetryableFailure("Sin conexión con Gmail")))
        assertTrue(gmailWasNeverReached(DeliveryResult.RetryableFailure("No se pudo abrir una conexión segura con Gmail")))
        // Cut after Gmail answered: the mail may already be on its way, so no second route.
        assertFalse(gmailWasNeverReached(DeliveryResult.RetryableFailure("Se cortó la conexión con Gmail")))
        assertFalse(gmailWasNeverReached(DeliveryResult.Sent()))
        assertFalse(gmailWasNeverReached(DeliveryResult.PermanentFailure("Sin conexión con Gmail")))
    }

    @Test fun `new alerts are kept and ordered like the power ones`() {
        val kinds = listOf(AlertKind.INTERNET_DOWN, AlertKind.INTERNET_RESTORED, AlertKind.SIM_DOWN, AlertKind.SIM_RESTORED)
        kinds.forEach { assertEquals(it, AlertKind.valueOf(it.name)) }
    }

    @Test fun `mails say one thing and one episode keeps one id`() {
        val down = InternetAlertFactory.wifiDown("Casa", Event.Down(Result.NO_INTERNET, t0), t0 + 2 * minute, utc)
        val back = InternetAlertFactory.wifiRestored("Casa", Event.Restored(t0, t0 + 47 * minute), utc)
        assertEquals("Casa: se cayó internet", down.title)
        assertEquals(AlertKind.INTERNET_DOWN, down.kind)
        assertEquals("Casa: volvió internet", back.title)
        assertEquals(down.eventId, back.eventId)
        assertEquals(down.orderingKey, back.orderingKey)
        assertTrue(back.body.contains("47 min"))
        val noWifi = InternetAlertFactory.wifiDown("Casa", Event.Down(Result.NO_NETWORK, t0), t0, utc)
        assertTrue(noWifi.body.contains("no está conectado al wifi"))
        val chip = InternetAlertFactory.simDown("Casa", Event.Down(Result.PORTAL, t0), t0, utc)
        assertEquals("Casa: el chip no tiene datos", chip.title)
        assertEquals(AlertKind.SIM_DOWN, chip.kind)
        assertEquals("Casa: el chip no tiene señal de datos",
            InternetAlertFactory.simDown("Casa", Event.Down(Result.NO_NETWORK, t0), t0, utc).title)
        val summary = InternetAlertFactory.wifiSummary("Casa", Event.Down(Result.NO_INTERNET, t0), 4)
        assertTrue(summary.title.contains("4 veces"))
        assertFalse(summary.eventId == down.eventId)
    }
}
