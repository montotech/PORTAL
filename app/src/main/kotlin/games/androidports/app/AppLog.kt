package games.androidports.app

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small on-device log for tracking down bugs:
 * - Recent events (page changes, downloads, errors), kept in memory and saved to a file now and then.
 * - Crashes: the stack trace and the events just before it, saved before the app closes.
 * - Freezes: a watchdog notices when the main thread stops responding for 1.5 s or more and saves what it was doing
 *   (its stack trace), which points straight at the code that hung.
 * - Android's own record of the last few times the app was closed (Android 11+), including full ANR traces.
 * Settings › Debug › Share Logs puts it all in one text file for sending.
 */
object AppLog {
    private const val KEEP = 600
    private val lines = ArrayDeque<String>()
    @Volatile private var dir: File? = null
    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val fileStamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
    @Volatile private var dirty = false

    fun init(app: Application) {
        // Folder setup and the rename touch the disk, so they run on a worker thread. [dir] is only set once the rename is
        // done: until then nothing is written, so this run's log can never be mistaken for the previous one.
        Thread({
            val d = File(app.filesDir, "logs").apply { mkdirs() }
            // Keep the last run's events next to this run's (renamed), so a hang that needed a restart still shows up.
            runCatching { File(d, "events.log").takeIf { it.exists() }?.renameTo(File(d, "events-previous.log")) }
            dir = d
        }, "portal-log-init").start()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, err ->
            runCatching {
                e("Crash", "Uncaught on ${t.name}", err)
                write("crash-${fileStamp.format(Date())}.txt", "Crash on thread ${t.name}\n\n${err.stackTraceToString()}\n\nRecent events:\n${snapshot()}")
                flush()
            }
            previous?.uncaughtException(t, err)
        }
        // The watchdog only runs while a screen of the app is visible, so it never wakes the phone in the background.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: android.app.Activity) { synchronized(visibleLock) { visible++; visibleLock.notifyAll() } }
            override fun onActivityStopped(a: android.app.Activity) { synchronized(visibleLock) { visible = (visible - 1).coerceAtLeast(0) } }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        startWatchdog()
        i("App", "Started ${BuildConfig.VERSION_NAME} on ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
    }

    fun i(tag: String, msg: String) = add("I", tag, msg)
    fun w(tag: String, msg: String) = add("W", tag, msg)
    fun e(tag: String, msg: String, t: Throwable? = null) = add("E", tag, msg + (t?.let { "\n" + it.stackTraceToString().take(4000) } ?: ""))

    private fun add(level: String, tag: String, msg: String) {
        val line = "${stamp.format(Date())} $level/$tag: $msg"
        synchronized(lines) {
            lines.addLast(line)
            while (lines.size > KEEP) lines.removeFirst()
        }
        dirty = true
        when (level) {
            "E" -> android.util.Log.e("Portal/$tag", msg)
            "W" -> android.util.Log.w("Portal/$tag", msg)
            else -> android.util.Log.i("Portal/$tag", msg)
        }
    }

    private fun snapshot(): String = synchronized(lines) { lines.joinToString("\n") }

    private fun write(name: String, text: String) {
        val d = dir ?: return
        runCatching { File(d, name).writeText(text) }
        // Only the newest few crash / freeze files are kept.
        listOf("crash-", "freeze-").forEach { p ->
            d.listFiles { f -> f.name.startsWith(p) }?.sortedByDescending { it.name }?.drop(8)?.forEach { it.delete() }
        }
    }

    private fun flush() {
        if (!dirty) return
        dirty = false
        val d = dir ?: return
        runCatching { File(d, "events.log").writeText(snapshot()) }
    }

    /** Pings the main thread every half second; if it hasn't answered within 1.5 s, saves its stack trace (once per stall). */
    private val visibleLock = Object()
    private var visible = 0

    private fun startWatchdog() {
        val main = Handler(Looper.getMainLooper())
        Thread({
            var lastFlush = SystemClock.uptimeMillis()
            while (true) {
                // In the background: write out what's pending, then sleep until a screen is shown again.
                synchronized(visibleLock) {
                    if (visible == 0) {
                        if (dirty) runCatching { flush() }
                        while (visible == 0) visibleLock.wait()
                    }
                }
                val answered = java.util.concurrent.atomic.AtomicBoolean(false)
                val sent = SystemClock.uptimeMillis()
                main.post { answered.set(true) }
                var reported = false
                while (!answered.get()) {
                    Thread.sleep(100)
                    val waited = SystemClock.uptimeMillis() - sent
                    if (!reported && waited >= 1500) {
                        reported = true
                        val trace = Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "    at $it" }
                        w("Freeze", "Main thread blocked for ${waited} ms")
                        write("freeze-${fileStamp.format(Date())}.txt", "Main thread blocked for at least ${waited} ms. It was here:\n$trace\n\nRecent events:\n${snapshot()}")
                    }
                    if (reported && waited % 5000 < 100) w("Freeze", "Still blocked after ${waited} ms")
                }
                val total = SystemClock.uptimeMillis() - sent
                if (reported) w("Freeze", "Main thread answered again after $total ms")
                if (SystemClock.uptimeMillis() - lastFlush > 10_000) { flush(); lastFlush = SystemClock.uptimeMillis() }
                Thread.sleep(500)
            }
        }, "portal-watchdog").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** Everything in one text file (device, recent events, crashes, freezes and Android's exit records). */
    fun export(context: Context): File {
        flush()
        val out = StringBuilder()
        out.appendLine("Portal ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) log, ${Date()}")
        out.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}, ${Build.HARDWARE}")
        val am = context.getSystemService(ActivityManager::class.java)
        runCatching {
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            out.appendLine("Memory: ${mi.availMem / 1_048_576} MB free of ${mi.totalMem / 1_048_576} MB, app limit ${am.memoryClass} MB (large ${am.largeMemoryClass} MB)")
        }
        out.appendLine("\n===== Recent events (this run) =====\n${snapshot()}")
        val d = dir
        if (d != null) {
            File(d, "events-previous.log").takeIf { it.exists() }?.let { out.appendLine("\n===== Events from the previous run =====\n${it.readText().takeLast(60_000)}") }
            d.listFiles { f -> f.name.startsWith("crash-") || f.name.startsWith("freeze-") }?.sortedByDescending { it.name }?.forEach { f ->
                out.appendLine("\n===== ${f.name} =====\n${f.readText().take(30_000)}")
            }
        }
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            am.getHistoricalProcessExitReasons(context.packageName, 0, 6).forEach { x ->
                out.appendLine("\n===== Android exit record: ${Date(x.timestamp)}, reason ${x.reason}, ${x.description ?: ""} =====")
                if (x.reason == android.app.ApplicationExitInfo.REASON_ANR || x.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    runCatching { x.traceInputStream?.bufferedReader()?.use { r -> out.appendLine(r.readText().take(120_000)) } }
                }
            }
        }
        val dirOut = File(context.cacheDir, "logs").apply { mkdirs() }
        dirOut.listFiles()?.forEach { it.delete() }
        return File(dirOut, "portal-log-${fileStamp.format(Date())}.txt").apply { writeText(out.toString()) }
    }

    /** Opens the share sheet with the exported log file. */
    fun share(context: Context) {
        val f = export(context)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Portal log").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share Portal log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
