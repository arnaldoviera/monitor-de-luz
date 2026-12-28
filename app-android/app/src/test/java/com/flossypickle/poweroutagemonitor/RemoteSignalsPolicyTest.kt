package com.flossypickle.poweroutagemonitor

import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertKind
import com.flossypickle.poweroutagemonitor.integrations.alerts.AlertMessage
import com.flossypickle.poweroutagemonitor.integrations.alerts.email.withBoardLink
import com.flossypickle.poweroutagemonitor.integrations.board.OutageBoardPolicy
import com.flossypickle.poweroutagemonitor.integrations.healthcheck.HealthcheckPolicy
import com.flossypickle.poweroutagemonitor.storage.EventHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSignalsPolicyTest {
    private val uuid = "5bf66975-d4c7-4bf5-bcc8-b8d8a82ea278"

    @Test fun `life signal accepts only the Healthchecks address or its code`() {
        val expected = "https://hc-ping.com/$uuid"
        assertEquals(expected, HealthcheckPolicy.normalizeUrl(" $expected/ "))
        assertEquals(expected, HealthcheckPolicy.normalizeUrl(uuid.uppercase()))
        assertNull(HealthcheckPolicy.normalizeUrl("http://hc-ping.com/$uuid"))
        assertNull(HealthcheckPolicy.normalizeUrl("https://example.com/$uuid"))
        assertNull(HealthcheckPolicy.normalizeUrl("$expected/fail"))
        assertNull(HealthcheckPolicy.normalizeUrl(""))
    }

    @Test fun `life signal is due every ten minutes and survives restarts and clock changes`() {
        assertEquals(1_000L, HealthcheckPolicy.nextPingAt(null, 1_000L))
        assertEquals(601_000L, HealthcheckPolicy.nextPingAt(1_000L, 2_000L))
        assertEquals(601_000L, HealthcheckPolicy.nextPingAt(1_000L, 600_999L))
        assertEquals(9_000_000L, HealthcheckPolicy.nextPingAt(1_000L, 9_000_000L))
        assertEquals(500L, HealthcheckPolicy.nextPingAt(1_000L, 500L))
    }

    @Test fun `board link must be a complete Apps Script address with its key`() {
        val link = "https://script.google.com/macros/s/AKfycbTESTTESTTESTTEST/exec?k=0123456789abcdef"
        assertEquals(link, OutageBoardPolicy.normalizeLink("  $link\n"))
        assertNull(OutageBoardPolicy.normalizeLink(link.substringBefore("?")))
        assertNull(OutageBoardPolicy.normalizeLink(link.replace("script.google.com", "script.google.com.evil.test")))
        assertNull(OutageBoardPolicy.normalizeLink("$link&otro=1"))
    }

    @Test fun `mails carry only the read-only board address`() {
        val base = "https://script.google.com/macros/s/AKfycbTESTTESTTESTTEST/exec"
        val link = "$base?k=0123456789abcdef&v=fedcba9876543210"
        assertEquals(link, OutageBoardPolicy.normalizeLink(link))
        assertEquals("0123456789abcdef", OutageBoardPolicy.writeKey(link))
        val view = "https://script.google.com/a/~/macros/s/AKfycbTESTTESTTESTTEST/exec?v=fedcba9876543210"
        assertEquals(view, OutageBoardPolicy.viewLink(link))
        assertNull(OutageBoardPolicy.viewLink("$base?k=0123456789abcdef"))
        assertNull(OutageBoardPolicy.viewLink(null))
        val message = AlertMessage("id", AlertKind.OUTAGE, "título", "12:46 h.")
        assertEquals("12:46 h.\n\nVer todos los cortes:\n$view",
            withBoardLink(message, OutageBoardPolicy.viewLink(link)).body)
        assertEquals(message, withBoardLink(message, null))
    }

    @Test fun `board receives the open outage first and then the history`() {
        val record = EventHistoryStore.Record(
            EventHistoryStore.KIND_BRIEF_INTERRUPTION, 1_000L, null, 5_000L, 90, 89
        )
        val open = OutageEngine.State(OutageEngine.Phase.PENDING_RESTORE, 20_000L, 10_000L, 80, 15_000L)
        val events = OutageBoardPolicy.events(listOf(record), open)
        assertEquals(listOf(10_000L, 1_000L), events.map { it.lostAtEpochMs })
        assertNull(events[0].restoredAtEpochMs)
        assertFalse(events[0].brief)
        assertEquals(5_000L, events[1].restoredAtEpochMs)
        assertTrue(events[1].brief)
        assertEquals(1, OutageBoardPolicy.events(listOf(record),
            open.copy(phase = OutageEngine.Phase.PENDING_OUTAGE)).size)
    }

    @Test fun `board copies changes promptly, retries with a pause and refreshes hourly`() {
        assertTrue(OutageBoardPolicy.isDue(1, null, null, null, 0L))
        assertTrue(OutageBoardPolicy.isDue(2, 1, 1_000L, 1_000L, 200_000L))
        assertFalse(OutageBoardPolicy.isDue(2, 1, 1_000L, 150_000L, 200_000L))
        // A confirmed outage must not wait for the retry interval after the "possible outage" copy.
        assertTrue(OutageBoardPolicy.isDue(2, 1, 141_000L, 140_000L, 200_000L))
        assertFalse(OutageBoardPolicy.isDue(1, 1, 1_000L, 1_000L, 900_000L))
        assertTrue(OutageBoardPolicy.isDue(1, 1, 1_000L, 1_000L, 901_000L))
        assertTrue(OutageBoardPolicy.isDue(1, 1, 9_000_000L, 9_000_000L, 1_000L))
    }
}
