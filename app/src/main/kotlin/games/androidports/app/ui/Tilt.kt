package games.androidports.app.ui

import games.androidports.app.Potato
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext

/**
 * How far the device (or a controller with motion sensors) is tilted away from how it's normally held, as x/y in
 * -1..1. "Normal" slowly follows the way you hold it, so only fresh movements tilt things. Listens only while used.
 */
@Composable
fun rememberTilt(snappy: Boolean = false): State<Offset> {
    val context = LocalContext.current
    val tilt = remember { mutableStateOf(Offset.Zero) }
    // Potato Mode: no motion sensors at all (everything that tilts stays level).
    val potato = Potato.on
    DisposableEffect(context, potato) {
        if (potato) { tilt.value = Offset.Zero; return@DisposableEffect onDispose { } }
        var baseX = Float.NaN
        var baseY = Float.NaN
        var curX = 0f
        var curY = 0f
        fun feed(gx: Float, gy: Float) {
            if (baseX.isNaN()) { baseX = gx; baseY = gy }
            // The resting position drifts toward how the device is held now (over ~2 s).
            // (Faster sensor readings in [snappy] mode, so a smaller step per reading keeps the same ~2 s.)
            val drift = if (snappy) 0.006f else 0.02f
            baseX += (gx - baseX) * drift
            baseY += (gy - baseY) * drift
            // Smooth the reading a little so covers don't jitter ([snappy]: barely, so the flask's liquid moves with
            // the hand instead of a beat later).
            val follow = if (snappy) 0.7f else 0.25f
            curX += ((gx - baseX) * 2.5f - curX) * follow
            curY += ((gy - baseY) * 2.5f - curY) * follow
            tilt.value = Offset(curX.coerceIn(-1f, 1f), curY.coerceIn(-1f, 1f))
        }
        val display = runCatching {
            if (Build.VERSION.SDK_INT >= 30) context.display
            else @Suppress("DEPRECATION") (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
        }.getOrNull()
        var lastRotation = -1
        // The phone's sensor reports in the phone's natural (portrait) frame; turn it into the screen's frame so
        // tilting works the same way in landscape.
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0] / SensorManager.GRAVITY_EARTH
                val y = e.values[1] / SensorManager.GRAVITY_EARTH
                val rot = display?.rotation ?: android.view.Surface.ROTATION_0
                if (rot != lastRotation) { lastRotation = rot; baseX = Float.NaN }
                when (rot) {
                    android.view.Surface.ROTATION_90 -> feed(-y, x)
                    android.view.Surface.ROTATION_180 -> feed(-x, -y)
                    android.view.Surface.ROTATION_270 -> feed(y, -x)
                    else -> feed(x, y)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        // A controller's sensor already matches how the controller is held.
        val padListener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) = feed(e.values[0] / SensorManager.GRAVITY_EARTH, e.values[1] / SensorManager.GRAVITY_EARTH)
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val managers = mutableListOf<SensorManager>()
        val pads = mutableListOf<SensorManager>()
        // The phone's own sensor…
        (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.let { sm ->
            val s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (s != null && sm.registerListener(listener, s, if (snappy) SensorManager.SENSOR_DELAY_FASTEST else SensorManager.SENSOR_DELAY_GAME)) managers += sm
        }
        // …and, on Android 12+, a connected controller's motion sensor (e.g. a DualSense or Switch Pro).
        if (Build.VERSION.SDK_INT >= 31) {
            InputDevice.getDeviceIds().toList().mapNotNull { id -> InputDevice.getDevice(id) }
                .filter { dev -> dev.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD }
                .forEach { d: InputDevice ->
                    runCatching {
                        val sm = d.sensorManager
                        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { s -> if (sm.registerListener(padListener, s, SensorManager.SENSOR_DELAY_GAME)) pads += sm }
                    }
                }
        }
        onDispose {
            managers.forEach { runCatching { it.unregisterListener(listener) } }
            pads.forEach { runCatching { it.unregisterListener(padListener) } }
        }
    }
    return tilt
}
