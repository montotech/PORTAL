package games.androidports.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import androidx.compose.runtime.staticCompositionLocalOf

enum class Haptic { Tick, Select, Heart, Dice }

/** Ways of turning the strength setting into a vibration (see [Haptics.play]). */
enum class HapticMethod(val label: String) {
    Auto("Auto"), Primitives("Primitives"), Amplitude("Amplitude"), Length("Length"), Pulses("Pulses"), Effects("Effects"),
}

/**
 * Small, tasteful vibrations on the phone and/or the connected controller. Each effect is a list of
 * (milliseconds, amplitude 0..255) steps, where amplitude 0 is a pause. The user's strength setting scales amplitude.
 */
class Haptics(private val context: Context) {
    /** Latest settings; updated from the UI whenever they change. */
    @Volatile var config: Settings = Settings()
    @Volatile private var padId = -1
    private var lastTick = 0L

    /** Remember which input device last pressed a button, so "controller" vibration goes to the right pad. */
    fun noteInput(deviceId: Int) {
        val d = InputDevice.getDevice(deviceId) ?: return
        if (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD) padId = deviceId
    }

    private fun has(v: Vibrator?) = v != null && runCatching { v.hasVibrator() }.getOrDefault(false)

    /**
     * Every motor Android lists for the device itself. Some handhelds (e.g. AYN Thor) leave the "default" one empty
     * and list their real motor only by number, so each one is tried, then the old single-motor service.
     */
    private fun deviceMotors(): List<Vibrator> = buildList {
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            context.getSystemService(VibratorManager::class.java)?.let { m ->
                add(m.defaultVibrator)
                m.vibratorIds.forEach { id -> runCatching { m.getVibrator(id) }.getOrNull()?.let(::add) }
            }
        }
        @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.let(::add)
    }

    private val phone: Vibrator? by lazy { deviceMotors().firstOrNull(::has) }

    /** The motors of an input device: its default one, each one it lists by number, and the old single motor. */
    private fun motorsOf(d: InputDevice): List<Vibrator> = buildList {
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            val m = d.vibratorManager
            add(m.defaultVibrator)
            m.vibratorIds.forEach { id -> runCatching { m.getVibrator(id) }.getOrNull()?.let(::add) }
        }
        @Suppress("DEPRECATION") runCatching { d.vibrator }.getOrNull()?.let(::add)
    }

    /**
     * The controller's motor: the pad that was used last, else any controller. A handheld's built-in controls don't
     * always say they're a gamepad (some are a keyboard or joystick), so if no gamepad has a motor, any real (not
     * virtual) input device with one counts.
     */
    private fun pad(): Vibrator? {
        val all = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter { !it.isVirtual }
        fun isPad(d: InputDevice) = d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
        val ordered = all.filter { it.id == padId } + all.filter { it.id != padId && isPad(it) } + all.filter { !isPad(it) }
        for (d in ordered) motorsOf(d).firstOrNull(::has)?.let { return it }
        return null
    }

    /** What Android reports about every motor, written to the log once (Settings › Advanced › Share logs). */
    private val inventoryLogged = java.util.concurrent.atomic.AtomicBoolean(false)
    fun logInventory() {
        if (!inventoryLogged.compareAndSet(false, true)) return
        runCatching {
            val dev = deviceMotors().joinToString { "id=${if (Build.VERSION.SDK_INT >= 31) it.id else -1} has=${has(it)} amp=${runCatching { it.hasAmplitudeControl() }.getOrDefault(false)}" }
            val inputs = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter { !it.isVirtual }
                .joinToString("; ") { d -> "${d.name} (0x${Integer.toHexString(d.sources)}): " + motorsOf(d).joinToString { "has=${has(it)}" } }
            AppLog.i("Vibration", "Device motors: [$dev] · Input devices: $inputs")
        }
    }

    private fun steps(h: Haptic): List<Pair<Long, Int>> = when (h) {
        Haptic.Tick -> listOf(10L to 80)
        Haptic.Select -> listOf(18L to 130)
        Haptic.Heart -> listOf(14L to 150, 70L to 0, 14L to 150)
        // Irregular little knocks, like a die tumbling to a stop.
        Haptic.Dice -> listOf(
            10L to 150, 45L to 0, 12L to 110, 60L to 0, 10L to 170, 38L to 0,
            14L to 90, 75L to 0, 10L to 130, 35L to 0, 18L to 180,
        )
    }

    fun perform(h: Haptic) = perform(h, config)

    /**
     * Plays a sample at a strength and target that aren't saved yet (the setup window, the Test button), without
     * changing [config].
     */
    fun sample(strength: Float, target: VibrationTarget, h: Haptic = Haptic.Heart) =
        perform(h, config.copy(vibration = true, vibrationStrength = strength, vibrationTarget = target))

    private fun perform(h: Haptic, c: Settings) {
        if (!c.vibration || c.vibrationStrength <= 0.01f) return
        if (h == Haptic.Tick) {
            val now = System.currentTimeMillis()
            if (now - lastTick < 45) return
            lastTick = now
        }
        val k = c.vibrationStrength.coerceIn(0f, 1f)
        val wantPhone = c.vibrationTarget != VibrationTarget.Controller
        val wantPad = c.vibrationTarget != VibrationTarget.Device
        runCatching {
            val p = pad()
            // No motor of the device's own: its built-in controls' motor (handhelds) does the device's buzzing.
            val device = phone ?: if (!wantPad) p else null
            if (wantPhone) device?.let { play(it, steps(h), k) }
            if (wantPad) p?.let { play(it, steps(h), k) }
        }
    }

    /** Plays one sample at the current settings, e.g. while the strength slider moves. */
    fun preview() = perform(Haptic.Select)

    /** How this device's motor follows the strength setting, for a small note under the slider. */
    fun describe(target: VibrationTarget): String {
        logInventory()
        val v = if (target == VibrationTarget.Controller) pad() else phone ?: pad()
        return when {
            v == null || !v.hasVibrator() -> "No vibration motor found"
            v.hasAmplitudeControl() -> "Strength sets how hard the motor runs"
            else -> "This motor is on/off only, so strength is made with short pulses"
        }
    }

    /**
     * Strength has to be felt, not just set, and devices disagree on what they honour, so there are several ways of
     * making it (picked under Settings › Debug, Auto by default):
     *  - Primitives: Android 11+ haptic primitives with a strength scale. Best where the device supports them.
     *  - Amplitude: the motor's power follows strength (some motors claim this and then ignore it).
     *  - Length: pulses get longer with strength. Works on every motor, including on/off-only ones and controllers.
     *  - Pulses: each pulse is chopped into on/off bursts whose on-share follows strength.
     * Auto uses primitives when the device has them, otherwise amplitude together with length, otherwise length.
     */
    private fun play(v: Vibrator, steps: List<Pair<Long, Int>>, k: Float) {
        if (!v.hasVibrator()) return
        val level = { a: Int -> (a / 180f * k).coerceIn(0f, 1f) }
        // Auto: gaming handhelds (Retroid, AYN, Anbernic, AYANEO…) feel strength best with the built-in effects (their
        // primitives even get weaker as strength goes up); phones with primitive support use those.
        val m = method.let { if (it == HapticMethod.Auto && v === phone && isGamingHandheld && Build.VERSION.SDK_INT >= 29) HapticMethod.Effects else it }
        val primitivesOk = Build.VERSION.SDK_INT >= 30 && runCatching {
            v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK)
        }.getOrDefault(false)
        when {
            (m == HapticMethod.Primitives || (m == HapticMethod.Auto && primitivesOk)) && Build.VERSION.SDK_INT >= 30 && primitivesOk -> {
                val c = VibrationEffect.startComposition()
                var gap = 0
                for ((ms, a) in steps) {
                    if (a == 0) { gap += ms.toInt(); continue }
                    val prim = if (ms >= 14) VibrationEffect.Composition.PRIMITIVE_CLICK else VibrationEffect.Composition.PRIMITIVE_TICK
                    // Squared, so the low end is really light (25% felt nearly as strong as full on some phones).
                    val l = level(a)
                    c.addPrimitive(prim, (l * l).coerceIn(0.02f, 1f), gap)
                    gap = 0
                }
                v.vibrate(c.compose())
            }
            m == HapticMethod.Effects && Build.VERSION.SDK_INT >= 29 -> {
                // Built-in effects in four strengths, lighter and shorter at the low end: 25% is the faint "low tick"
                // primitive where the motor has it (otherwise a tick), 50% a tick, 75% a click, full strength the heavy click.
                val lowTickOk = Build.VERSION.SDK_INT >= 31 && runCatching {
                    v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                }.getOrDefault(false)
                if (k < 0.375f && lowTickOk && Build.VERSION.SDK_INT >= 31) {
                    v.vibrate(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1f).compose())
                } else {
                    val id = when {
                        k < 0.625f -> VibrationEffect.EFFECT_TICK
                        k < 0.8f -> VibrationEffect.EFFECT_CLICK
                        else -> VibrationEffect.EFFECT_HEAVY_CLICK
                    }
                    v.vibrate(VibrationEffect.createPredefined(id))
                }
            }
            (m == HapticMethod.Amplitude || m == HapticMethod.Auto) && v.hasAmplitudeControl() -> {
                // Auto also lengthens pulses a little with strength, since many motors flatten out the power range.
                val stretch = if (m == HapticMethod.Auto) 0.6f + 0.8f * k else 1f
                val t = ArrayList<Long>()
                val amps = ArrayList<Int>()
                for ((ms, a) in steps) {
                    if (a == 0) { t += ms; amps += 0; continue }
                    t += (maxOf(ms, MIN_PULSE_MS) * stretch).toLong().coerceAtLeast(6L)
                    amps += (255f * level(a)).toInt().coerceIn(1, 255)
                }
                v.vibrate(VibrationEffect.createWaveform(t.toLongArray(), amps.toIntArray(), -1))
            }
            m == HapticMethod.Pulses -> {
                // Timings alternate off/on, starting with off.
                val out = arrayListOf(0L)
                var on = false
                fun add(ms: Long, isOn: Boolean) {
                    if (ms <= 0) return
                    if (isOn == on) out[out.size - 1] = out.last() + ms else { out += ms; on = isOn }
                }
                for ((ms, a) in steps) {
                    if (a == 0) { add(ms, false); continue }
                    val total = maxOf(ms, MIN_PULSE_MS) * 2
                    val l = level(a)
                    if (l >= 0.95f) { add(total, true); continue }
                    var left = total
                    while (left > 0) {
                        val period = minOf(PWM_PERIOD_MS, left)
                        val onMs = (period * l).toLong().coerceAtLeast(2L)
                        add(onMs, true)
                        add(period - onMs, false)
                        left -= period
                    }
                }
                v.vibrate(VibrationEffect.createWaveform(out.toLongArray(), -1))
            }
            else -> {
                // Length: on/off only, so strength becomes how long each pulse runs (4 ms at the lightest, about
                // 3x the design length at full).
                val out = arrayListOf(0L)
                for ((ms, a) in steps) {
                    if (a == 0) { out[out.size - 1] = out.last() + ms; continue }
                    val l = level(a)
                    out += (4f + ms * 3f * l).toLong().coerceAtLeast(4L)
                    out += 0L
                }
                if (out.last() == 0L) out.removeAt(out.size - 1)
                v.vibrate(VibrationEffect.createWaveform(out.toLongArray(), -1))
            }
        }
    }

    private val isGamingHandheld: Boolean by lazy {
        val id = listOf(Build.MANUFACTURER, Build.BRAND, Build.MODEL, Build.DEVICE).joinToString(" ").lowercase()
        listOf("retroid", "moorechip", "ayn", "odin", "anbernic", "ayaneo", "thor", "powkiddy", "gpd", "miyoo").any { it in id }
    }

    /** What this device's main motor supports, for the Debug section. */
    fun capabilities(): String {
        logInventory()
        val v = phone ?: pad() ?: return "No vibration motor"
        val parts = mutableListOf<String>()
        parts += if (v.hasAmplitudeControl()) "amplitude control" else "on/off only"
        if (Build.VERSION.SDK_INT >= 30) {
            val prims = runCatching { v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK) }.getOrDefault(false)
            parts += if (prims) "primitives" else "no primitives"
        }
        parts += if (pad() != null) "controller motor found" else "no controller motor"
        return parts.joinToString(" · ")
    }

    /** Which way strength is made (Settings › Debug). Remembered on the device. */
    var method: HapticMethod
        get() = HapticMethod.entries.firstOrNull { it.name == prefs.getString("method", null) } ?: HapticMethod.Auto
        set(value) { prefs.edit().putString("method", value.name).apply() }
    private val prefs by lazy { context.getSharedPreferences("haptics", Context.MODE_PRIVATE) }

    private companion object {
        const val MIN_PULSE_MS = 22L
        const val PWM_PERIOD_MS = 20L
    }
}

val LocalHaptics = staticCompositionLocalOf<Haptics?> { null }
