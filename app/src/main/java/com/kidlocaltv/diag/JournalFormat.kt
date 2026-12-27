package com.kidlocaltv.diag

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the previous run left behind in its heartbeat file. */
data class Heartbeat(
    val time: String,
    val pid: Int,
    val uptimeSec: Long,
    /** The device's boot counter; null before Android 7. */
    val bootCount: Int?,
    /** True when no activity of the app was visible any more: the app had been left. */
    val away: Boolean,
    /** The resumed activity, or "none". */
    val front: String,
    val playing: Boolean,
    val video: String,
    val availMb: Long,
    val lowMemory: Boolean,
    val pssMb: Long,
)

/** The parts of the journal that need no Android classes: text formats, size limit, summary. */
object JournalFormat {
    private const val MAX_VALUE = 500
    private const val STACK_LINES = 30
    private const val INDENT = "    "

    fun time(millis: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))

    /** One event: `<time> pid=<pid> up=<seconds> <event> key=value ...` */
    fun line(millis: Long, pid: Int, uptimeSec: Long, event: String, details: List<Pair<String, Any?>> = emptyList()): String =
        buildString {
            append(time(millis)).append(" pid=").append(pid).append(" up=").append(uptimeSec).append(' ').append(event)
            for ((key, value) in details) append(' ').append(key).append('=').append(value(value))
        }

    /** A value on one line, without any login inside a URL, quoted when it has spaces or quotes. */
    fun value(value: Any?): String {
        val text = when (value) {
            is Boolean -> if (value) "yes" else "no"
            else -> clean(value.toString())
        }
        return if (text.isEmpty() || text.any { it == ' ' || it == '"' || it == '=' }) {
            "\"" + text.replace("\"", "'") + "\""
        } else {
            text
        }
    }

    private fun clean(text: String): String =
        hideLogins(text).replace('\n', ' ').replace('\r', ' ').take(MAX_VALUE)

    private fun hideLogins(text: String) = text.replace(Regex("://[^/\\s]*@"), "://***@")

    /**
     * The first [STACK_LINES] lines of a printed stack trace, indented under their `crash` line.
     * Later "Caused by" lines are kept too: they often name the real reason.
     */
    fun stack(trace: String): String =
        trace.trimEnd().lines()
            .filterIndexed { index, line -> index < STACK_LINES || line.startsWith("Caused by") }
            .joinToString("\n") { INDENT + hideLogins(it.trim()).take(MAX_VALUE) }

    /**
     * [content] when it fits in [maxBytes]; otherwise about its newer half, starting at an event
     * line (never in the middle of a line or of a stack trace).
     */
    fun limit(content: ByteArray, maxBytes: Int): ByteArray {
        if (content.size <= maxBytes) return content
        var start = content.size - maxBytes / 2
        while (start < content.size) {
            if (content[start - 1] == '\n'.code.toByte() && content[start] != ' '.code.toByte()) break
            start++
        }
        return content.copyOfRange(start, content.size)
    }

    fun heartbeat(beat: Heartbeat): String = listOf(
        "time" to beat.time,
        "pid" to beat.pid,
        "up" to beat.uptimeSec,
        "boot" to (beat.bootCount ?: ""),
        "state" to if (beat.away) "away" else "visible",
        "front" to beat.front,
        "playing" to if (beat.playing) "yes" else "no",
        "video" to clean(beat.video),
        "avail_mb" to beat.availMb,
        "low_mem" to if (beat.lowMemory) "yes" else "no",
        "pss_mb" to beat.pssMb,
    ).joinToString("") { (key, value) -> "$key=$value\n" }

    /** Null when the text is missing or damaged (for example cut short by a power loss). */
    fun parseHeartbeat(text: String?): Heartbeat? {
        val map = text?.lines()?.filter { '=' in it }?.associate { it.substringBefore('=') to it.substringAfter('=') }
            ?: return null
        return Heartbeat(
            time = map["time"] ?: return null,
            pid = map["pid"]?.toIntOrNull() ?: return null,
            uptimeSec = map["up"]?.toLongOrNull() ?: return null,
            bootCount = map["boot"]?.toIntOrNull(),
            away = map["state"] == "away",
            front = map["front"] ?: return null,
            playing = map["playing"] == "yes",
            video = map["video"] ?: "",
            availMb = map["avail_mb"]?.toLongOrNull() ?: return null,
            lowMemory = map["low_mem"] == "yes",
            pssMb = map["pss_mb"]?.toLongOrNull() ?: return null,
        )
    }

    /**
     * The details of the `start` event about the run before this one.
     *
     * @param crashed a Java exception was recorded since the last start.
     * @param uptimeSec the device uptime now; lower than in [last] means the TV has restarted.
     */
    fun previousRun(last: Heartbeat?, crashed: Boolean, uptimeSec: Long, bootCount: Int?): List<Pair<String, Any?>> {
        val ended = when {
            crashed -> "crash"
            last == null -> "unknown"
            last.away -> "left"
            else -> "died_in_front"
        }
        if (last == null) return listOf("ended" to ended)
        val restarted = uptimeSec < last.uptimeSec ||
            (bootCount != null && last.bootCount != null && bootCount != last.bootCount)
        return listOf(
            "ended" to ended,
            "device_restarted" to restarted,
            "last_seen" to last.time,
            "last_pid" to last.pid,
            "last_up" to last.uptimeSec,
            "front" to last.front,
            "playing" to last.playing,
            "video" to last.video,
            "avail_mb" to last.availMb,
            "low_mem" to last.lowMemory,
            "pss_mb" to last.pssMb,
        )
    }
}
