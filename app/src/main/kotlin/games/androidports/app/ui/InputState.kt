package games.androidports.app.ui

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private fun anyGamepad(): Boolean = InputDevice.getDeviceIds().any { id ->
    val d = InputDevice.getDevice(id) ?: return@any false
    !d.isVirtual && (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
        d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)
}

/** True while a controller is connected (built-in handheld controls count). Updates as controllers come and go. */
@Composable
fun rememberGamepadConnected(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(anyGamepad()) }
    DisposableEffect(context) {
        val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { state.value = anyGamepad() }
            override fun onInputDeviceRemoved(deviceId: Int) { state.value = anyGamepad() }
            override fun onInputDeviceChanged(deviceId: Int) { state.value = anyGamepad() }
        }
        im.registerInputDeviceListener(listener, null)
        onDispose { im.unregisterInputDeviceListener(listener) }
    }
    return state
}

/** Gamepad connected state for anything below the app root (the dock hides its shoulder-button hints without one). */
val LocalGamepadConnected = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Extra controller hints a page adds to the corner hint card while something special has the highlight. */
object PageHints {
    /** The Library cover flow has the highlight: show D-pad to browse and right-stick spin to quick scroll. */
    var coverFlow by androidx.compose.runtime.mutableStateOf(false)

    /** Something on the page that wants LT/RT for itself while it has the highlight (the Home featured carousel). */
    var trigger: ((Int) -> Boolean)? = null

    /** The page has its own Refresh (L3) worth hinting at (the Library: check for updates). */
    var refresh by androidx.compose.runtime.mutableStateOf(false)

    /** Game ids (from, to) of a switch between versions of the same port: that page change fades instead of sliding. */
    var versionSwitch: Pair<String, String>? = null

    /** That switch was made with the controller: the new page puts the highlight back on the toggle. */
    var versionSwitchFocus = false

    /** A report tapped on the Compatibility page: the game page opens at it, with its notes open. */
    var openReport: String? = null
}
