package com.kidlocaltv.diag

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * A small record kept on the device, to find out afterwards why the app stopped:
 * `files/journal.log` has one line per event, `files/heartbeat` the latest state of the process.
 *
 * All writing happens on one background thread, except for an uncaught exception, which is written
 * by the failing thread itself. Nothing here ever throws into the app.
 */
object Journal {
    private const val MAX_BYTES = 200 * 1024
    private const val HEARTBEAT_SECONDS = 30L

    private val pending = ConcurrentLinkedQueue<String>()
    private val fileLock = Any()

    @Volatile private var worker: ScheduledExecutorService? = null
    private lateinit var app: Context
    private lateinit var log: File
    private lateinit var beatFile: File
    private lateinit var crashMarker: File
    private var bootCount: Int? = null

    /** Activities between onStart and onStop. Main thread only. */
    private val visible = mutableSetOf<Activity>()
    @Volatile private var away = true
    @Volatile private var front = "none"
    @Volatile private var playing = false
    @Volatile private var video = ""

    fun start(application: Application) {
        if (worker != null) return
        try {
            app = application
            val dir = application.filesDir
            log = File(dir, "journal.log")
            beatFile = File(dir, "heartbeat")
            crashMarker = File(dir, "crashed")
            bootCount = readBootCount()

            // Read before the first write of this run replaces them.
            val last = JournalFormat.parseHeartbeat(readText(beatFile))
            val crashed = crashMarker.exists()
            crashMarker.delete()

            val executor = Executors.newSingleThreadScheduledExecutor { task ->
                Thread(task, "journal").apply { isDaemon = true }
            }
            worker = executor
            installCrashHandler()
            val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
            event(
                "start",
                "version" to version,
                "android" to Build.VERSION.SDK_INT,
                *JournalFormat.previousRun(last, crashed, uptimeSec(), bootCount).toTypedArray(),
            )
            application.registerActivityLifecycleCallbacks(Lifecycle)
            executor.scheduleWithFixedDelay(::writeHeartbeat, 0, HEARTBEAT_SECONDS, TimeUnit.SECONDS)
        } catch (_: Exception) {
            // Diagnostics must never stop the app.
        }
    }

    /** Records an event. Returns at once; does nothing before [start]. */
    fun event(name: String, vararg details: Pair<String, Any?>) {
        val executor = worker ?: return
        pending.add(format(name, details.asList()))
        executor.execute(::flush)
    }

    /** [fileName] is now the video on screen. A file name only, never a path or URL. */
    fun videoStarted(fileName: String) {
        video = fileName
        event("video", "file" to fileName)
    }

    fun videoPlaying(isPlaying: Boolean) {
        playing = isPlaying
    }

    /** A memory warning: recorded, and the heartbeat brought up to date. */
    fun memoryWarning(level: String) {
        event("trim", "level" to level)
        beatSoon()
    }

    private fun beatSoon() {
        worker?.execute(::writeHeartbeat)
    }

    private fun format(name: String, details: List<Pair<String, Any?>>) =
        JournalFormat.line(System.currentTimeMillis(), Process.myPid(), uptimeSec(), name, details)

    private fun uptimeSec() = SystemClock.elapsedRealtime() / 1000

    private fun readBootCount(): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }
        } else {
            null
        }

    private fun readText(file: File): String? = try {
        if (file.exists()) file.readText() else null
    } catch (_: Exception) {
        null
    }

    private fun flush() {
        try {
            synchronized(fileLock) {
                if (pending.isEmpty()) return
                val text = StringBuilder()
                while (true) text.appendLine(pending.poll() ?: break)
                write(log, text.toString().toByteArray(), append = true)
                if (log.length() > MAX_BYTES) replace(log, JournalFormat.limit(log.readBytes(), MAX_BYTES))
            }
        } catch (_: Exception) {
        }
    }

    private fun write(file: File, bytes: ByteArray, append: Boolean) {
        FileOutputStream(file, append).use {
            it.write(bytes)
            it.fd.sync() // the TV may be switched off at any moment
        }
    }

    /** Never leaves half a file behind. */
    private fun replace(file: File, bytes: ByteArray) {
        val next = File(file.path + ".tmp")
        write(next, bytes, append = false)
        next.renameTo(file)
    }

    private fun writeHeartbeat() {
        // Everything is caught: a throwing task would end the repeating schedule.
        try {
            val memory = ActivityManager.MemoryInfo()
            (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val beat = Heartbeat(
                time = JournalFormat.time(System.currentTimeMillis()),
                pid = Process.myPid(),
                uptimeSec = uptimeSec(),
                bootCount = bootCount,
                away = away,
                front = front,
                playing = playing,
                video = video,
                availMb = memory.availMem / (1024 * 1024),
                lowMemory = memory.lowMemory,
                pssMb = Debug.getPss() / 1024, // in KB; includes LibVLC's native memory
            )
            synchronized(fileLock) { replace(beatFile, JournalFormat.heartbeat(beat).toByteArray()) }
        } catch (_: Throwable) {
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val details = listOf("thread" to thread.name, "type" to error.javaClass.name, "message" to error.message)
                pending.add(format("crash", details) + "\n" + JournalFormat.stack(trace))
                synchronized(fileLock) { write(crashMarker, byteArrayOf(), append = false) }
                flush()
            } catch (_: Throwable) {
            } finally {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    private object Lifecycle : Application.ActivityLifecycleCallbacks {
        private fun record(event: String, activity: Activity) =
            event(event, "activity" to activity.javaClass.simpleName, "finishing" to activity.isFinishing)

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = record("created", activity)

        override fun onActivityStarted(activity: Activity) {
            visible += activity
            away = false
            record("started", activity)
            beatSoon()
        }

        override fun onActivityResumed(activity: Activity) {
            front = activity.javaClass.simpleName
            record("resumed", activity)
            beatSoon()
        }

        override fun onActivityPaused(activity: Activity) {
            front = "none"
            record("paused", activity)
            beatSoon()
        }

        override fun onActivityStopped(activity: Activity) {
            gone(activity)
            record("stopped", activity)
            beatSoon()
        }

        override fun onActivityDestroyed(activity: Activity) {
            gone(activity)
            record("destroyed", activity)
            beatSoon()
        }

        private fun gone(activity: Activity) {
            visible -= activity
            away = visible.isEmpty()
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }
}
