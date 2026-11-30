package games.androidports.app.ui

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Left stick (and hat) navigation, and right-stick scrolling, inside a popup or dialog window. The main window turns stick pushes into D-pad
 * presses itself (MainActivity), but a popup is its own window and gets the stick events instead, so they'd do nothing
 * there. Call this inside the popup's content: pushes become D-pad presses for that window, repeating while held.
 */
/** A popup can claim a controller button for itself (the ⋮ menu: the button that opened it closes it). */
object PopupKeys {
    var onKey: ((androidx.compose.ui.input.key.Key) -> Boolean)? = null
}

@Composable
fun PopupStickNav() {
    val view = LocalView.current
    DisposableEffect(view) {
        val root = view.rootView
        // The popup's window: every controller button goes through here first. After the screen is touched Android is
        // in "touch mode", where nothing shows the selector and the first presses can go nowhere; any controller
        // input (any button, trigger, bumper, D-pad or stick) takes the popup out of touch mode and brings the
        // selector back, then the press is delivered.
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            ?: generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val original = window?.callback
        fun isPad(e: KeyEvent) = KeyEvent.isGamepadButton(e.keyCode) ||
            e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER || e.isFromSource(InputDevice.SOURCE_GAMEPAD)
        fun wakeFromTouch(): Boolean {
            if (!root.isInTouchMode && root.hasFocus()) return false
            root.requestFocusFromTouch()
            return true
        }
        if (window != null && original != null && (view.parent is androidx.compose.ui.window.DialogWindowProvider)) {
            window.callback = object : android.view.Window.Callback by original {
                // A touch in a popup counts as activity too (keeps the screensaver away).
                override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
                    games.androidports.app.ui.CompanionState.poke()
                    return original.dispatchTouchEvent(event)
                }
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    games.androidports.app.ui.CompanionState.poke()
                    if (isPad(event)) {
                        if (event.action == KeyEvent.ACTION_DOWN && PopupKeys.onKey?.invoke(androidx.compose.ui.input.key.Key(event.keyCode)) == true) return true
                        if (wakeFromTouch()) {
                            if (event.action == KeyEvent.ACTION_DOWN) {
                                val copy = KeyEvent(event)
                                Handler(Looper.getMainLooper()).postDelayed({ original.dispatchKeyEvent(copy) }, 60)
                            }
                            return true
                        }
                    }
                    return original.dispatchKeyEvent(event)
                }
            }
        }
        val handler = Handler(Looper.getMainLooper())
        val dir = IntArray(2)
        var repeatCode = 0
        var device = 0
        // Popups that aren't dialogs (menus, bottom sheets): a controller press that nothing took (no selector showing
        // after a tap) brings the selector back and is then delivered.
        val unhandled = androidx.core.view.ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            if (!isPad(event)) return@OnUnhandledKeyEventListenerCompat false
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return@OnUnhandledKeyEventListenerCompat false
            if (!root.isInTouchMode && root.findFocus() != null) return@OnUnhandledKeyEventListenerCompat false
            root.requestFocusFromTouch()
            val copy = KeyEvent(event)
            Handler(Looper.getMainLooper()).postDelayed({ root.dispatchKeyEvent(copy); root.dispatchKeyEvent(KeyEvent.changeAction(copy, KeyEvent.ACTION_UP)) }, 60)
            true
        }
        androidx.core.view.ViewCompat.addOnUnhandledKeyEventListener(root, unhandled)
        fun send(code: Int) {
            // Back from touch mode first, so the stick brings the selector back too.
            if (root.isInTouchMode) root.requestFocusFromTouch()
            val now = android.os.SystemClock.uptimeMillis()
            root.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0, 0, InputDevice.SOURCE_DPAD))
            root.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, 0, device, 0, 0, InputDevice.SOURCE_DPAD))
        }
        val repeater = object : Runnable {
            override fun run() {
                if (repeatCode == 0) return
                send(repeatCode)
                handler.postDelayed(this, 110)
            }
        }
        // Right stick: scrolls whatever list is in the middle of the popup, like a mouse wheel, smoothly while held
        // (same speed as the main window).
        var rsY = 0f
        var lastFrame = 0L
        var scrolling = false
        val density = view.resources.displayMetrics.density
        val factor = android.view.ViewConfiguration.get(view.context).scaledVerticalScrollFactor.takeIf { it > 0f } ?: 64f
        val scrollFrame = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (rsY == 0f || !root.isAttachedToWindow) { scrolling = false; return }
                val dt = if (lastFrame == 0L) 1f / 60f else ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
                lastFrame = frameTimeNanos
                val px = 910f * density * rsY * kotlin.math.abs(rsY) * dt
                val now = android.os.SystemClock.uptimeMillis()
                val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
                val coords = arrayOf(MotionEvent.PointerCoords().apply {
                    x = root.width / 2f; y = root.height * 0.55f
                    setAxisValue(MotionEvent.AXIS_VSCROLL, -px / factor)
                })
                val ev = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
                root.dispatchGenericMotionEvent(ev)
                ev.recycle()
                android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
        root.setOnGenericMotionListener { _, ev ->
            if (!ev.isFromSource(InputDevice.SOURCE_JOYSTICK) || ev.action != MotionEvent.ACTION_MOVE) return@setOnGenericMotionListener false
            val ry = ev.getAxisValue(MotionEvent.AXIS_RZ)
            rsY = if (kotlin.math.abs(ry) < 0.18f) 0f else ry
            if (rsY != 0f && !scrolling) { scrolling = true; lastFrame = 0L; android.view.Choreographer.getInstance().postFrameCallback(scrollFrame) }
            listOf(MotionEvent.AXIS_X to MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_X to MotionEvent.AXIS_HAT_Y).forEachIndexed { i, (ax, ay) ->
                val x = ev.getAxisValue(ax)
                val y = ev.getAxisValue(ay)
                // Same give as the main window: past 50% starts a move, back under 30% stops it.
                val on = if (dir[i] != 0) 0.3f else 0.5f
                val d = when {
                    kotlin.math.abs(x) < on && kotlin.math.abs(y) < on -> 0
                    kotlin.math.abs(x) > kotlin.math.abs(y) -> if (x > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    else -> if (y > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
                }
                if (d == dir[i]) return@forEachIndexed
                dir[i] = d
                handler.removeCallbacks(repeater)
                if (d == 0) { if (dir.all { it == 0 }) repeatCode = 0; return@forEachIndexed }
                device = ev.deviceId
                send(d)
                repeatCode = d
                handler.postDelayed(repeater, 380)
            }
            true
        }
        onDispose {
            androidx.core.view.ViewCompat.removeOnUnhandledKeyEventListener(root, unhandled)
            if (window != null && original != null && window.callback !== original) window.callback = original
            rsY = 0f
            android.view.Choreographer.getInstance().removeFrameCallback(scrollFrame)
            handler.removeCallbacks(repeater)
            root.setOnGenericMotionListener(null)
        }
    }
}
