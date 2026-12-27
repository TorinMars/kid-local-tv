package com.kidlocaltv.diag

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalFormatTest {
    private val beat = Heartbeat(
        time = "2026-01-02 03:04:05", pid = 100, uptimeSec = 5_000, bootCount = 7, away = false,
        front = "PlayerActivity", playing = true, video = "Big Truck = 1.mp4", availMb = 210,
        lowMemory = false, pssMb = 95,
    )

    private fun summary(
        last: Heartbeat?,
        crashed: Boolean = false,
        uptime: Long = 6_000,
        boot: Int? = 7,
    ) = JournalFormat.previousRun(last, crashed, uptime, boot).toMap()

    @Test
    fun formatsOneLinePerEvent() {
        val line = JournalFormat.line(0, 12, 34, "video", listOf("file" to "a b\n\"c\".mp4", "ok" to true))
        assertTrue(line, line.matches(Regex("""\d{4}-\d\d-\d\d \d\d:\d\d:\d\d pid=12 up=34 video .*""")))
        assertTrue(line, line.endsWith(""" video file="a b 'c'.mp4" ok=yes"""))
    }

    @Test
    fun hidesLoginsInUrls() {
        assertEquals("\"open smb://***@host/a failed\"", JournalFormat.value("open smb://user:pw@host/a failed"))
        assertEquals("    at smb://***@host", JournalFormat.stack("at smb://u:p@host"))
    }

    @Test
    fun keepsThirtyStackLinesAndLaterCauses() {
        val trace = (1..40).joinToString("\n") { "\tat frame$it" } + "\nCaused by: java.io.IOException\n\tat deep\n"
        val lines = JournalFormat.stack(trace).lines()
        assertEquals(31, lines.size)
        assertEquals("    at frame30", lines[29])
        assertEquals("    Caused by: java.io.IOException", lines[30])
    }

    @Test
    fun keepsASmallJournal() {
        val content = "one\ntwo\n".toByteArray()
        assertArrayEquals(content, JournalFormat.limit(content, 100))
    }

    @Test
    fun dropsTheOlderHalfAtALineStart() {
        val content = (1..100).joinToString("") { "line %03d\n".format(it) }.toByteArray() // 900 bytes
        val kept = String(JournalFormat.limit(content, 800))
        assertTrue(kept.length <= 400)
        assertTrue(kept, kept.startsWith("line 0"))
        assertTrue(kept.endsWith("line 100\n"))
    }

    @Test
    fun doesNotStartInsideAStackTrace() {
        val content = ("old\n".repeat(20) + "crash\n" + "    at x\n".repeat(5) + "start\n").toByteArray()
        assertEquals("start\n", String(JournalFormat.limit(content, 100)))
    }

    @Test
    fun readsBackTheHeartbeat() {
        assertEquals(beat, JournalFormat.parseHeartbeat(JournalFormat.heartbeat(beat)))
        assertNull(JournalFormat.parseHeartbeat(null))
        assertNull(JournalFormat.parseHeartbeat(""))
        assertNull(JournalFormat.parseHeartbeat(JournalFormat.heartbeat(beat).take(30)))
    }

    @Test
    fun previousRunCrashed() {
        assertEquals("crash", summary(beat, crashed = true)["ended"])
        assertEquals("crash", summary(null, crashed = true)["ended"])
    }

    @Test
    fun previousRunWasLeft() {
        assertEquals("left", summary(beat.copy(away = true, front = "none"))["ended"])
    }

    @Test
    fun previousRunDiedInFront() {
        val result = summary(beat)
        assertEquals("died_in_front", result["ended"])
        assertEquals(false, result["device_restarted"])
        assertEquals("PlayerActivity", result["front"])
        assertEquals(210L, result["avail_mb"])
    }

    @Test
    fun deviceRestarted() {
        assertEquals(true, summary(beat, uptime = 60)["device_restarted"])
        // Up for longer than before, but the boot counter moved on.
        assertEquals(true, summary(beat, boot = 8)["device_restarted"])
        assertEquals(false, summary(beat, boot = null)["device_restarted"])
    }

    @Test
    fun firstRun() {
        assertEquals(mapOf("ended" to "unknown"), summary(null))
    }
}
