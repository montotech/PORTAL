package games.androidports.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Potato Mode: a lighter app for low-powered devices (e.g. the Anbernic RG DS's RK3568). It switches off the
 * always-running extras (animated background, game art behind lists, frosted glass, the selector's glow, tilt,
 * cover reflections, the Home carousel's auto-play and the bottom screen's drifting art).
 *
 * Settings › Appearance › Potato Mode is Auto (on for low-powered devices), On or Off.
 */
object Potato {
    /**
     * Potato Mode: while Home's front Featured picture is still loading, other images (the rails' covers) wait, so the
     * one picture that's on screen first gets the whole connection and the slow processor to itself instead of queueing
     * behind dozens of covers. Opens once that picture is in (or after a few seconds, whatever happens).
     */
    var imagesHeld by androidx.compose.runtime.mutableStateOf(false)

    /** Whether Potato Mode is in effect right now. Read by drawing code everywhere; set by the app's root. */
    var on by mutableStateOf(false)

    @Volatile private var cached: Boolean? = null

    /**
     * True on devices that are likely to struggle: Android's own "low RAM" flag, 3 GB of RAM or less, a Rockchip
     * RK35xx chip, or no CPU core faster than 2.2 GHz (all slow, efficiency-type cores).
     */
    fun lowPowered(context: Context): Boolean = cached ?: run {
        // The hardware never changes, so the answer is kept: /sys reads and the Regex only ever run once per install.
        val prefs = context.getSharedPreferences("potato", Context.MODE_PRIVATE)
        if (prefs.contains(DETECTED_KEY)) prefs.getBoolean(DETECTED_KEY, false)
        else detect(context).also { prefs.edit().putBoolean(DETECTED_KEY, it).apply() }
    }.also { cached = it }

    private const val DETECTED_KEY = "detected_v1"

    /**
     * What [on] should be before settings have loaded: the last answer the app used (so a device in Potato Mode starts
     * its first frame in Potato Mode), or on the very first launch the hardware check.
     */
    fun startValue(context: Context): Boolean {
        val prefs = context.getSharedPreferences("potato", Context.MODE_PRIVATE)
        return if (prefs.contains("on")) prefs.getBoolean("on", false) else lowPowered(context)
    }

    private val RK_SOC = Regex("rk35|rk33|rk32", RegexOption.IGNORE_CASE)
    private val CPU_DIR = Regex("cpu\\d+")

    private fun detect(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (am.isLowRamDevice) return@runCatching true
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        // totalMem reads a bit under the label: this catches 3 GB devices and below.
        if (mem.totalMem in 1..(3_300L * 1024 * 1024)) return@runCatching true
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        if (RK_SOC.containsMatchIn(soc + " " + Build.HARDWARE + " " + Build.BOARD)) return@runCatching true
        val maxKhz = java.io.File("/sys/devices/system/cpu").listFiles { f -> f.name.matches(CPU_DIR) }.orEmpty()
            .mapNotNull { runCatching { java.io.File(it, "cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull() }
            .maxOrNull()
        maxKhz != null && maxKhz < 2_200_000L
    }.getOrDefault(false)

    /** Mirrors the current answer for the image loader, which is set up before settings load (used from the next start). */
    fun remember(context: Context, on: Boolean) {
        context.getSharedPreferences("potato", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
    }

    fun lastKnown(context: Context): Boolean = context.getSharedPreferences("potato", Context.MODE_PRIVATE).getBoolean("on", false)
}
