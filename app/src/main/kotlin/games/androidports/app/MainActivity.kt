package games.androidports.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Color
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import games.androidports.app.ui.AppRoot
import games.androidports.app.ui.AppTheme
import games.androidports.app.ui.isDarkTheme

class MainActivity : ComponentActivity() {
    private val viewModel: CatalogViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = application as App
                CatalogViewModel(app.repository, app.favorites, app.settings)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LaunchRequest.fromIntent(intent)
        ApkInstaller.host = java.lang.ref.WeakReference(this)
        // The app is called PORTAL everywhere (only the logo is drawn with the Λ).
        title = "PORTAL"
        // D-pad past the last thing that can be highlighted: the page keeps scrolling (see PadInput.scrollPage).
        PadInput.scrollPage = { px -> glide(px) }
        enableEdgeToEdge()
        setContent {
            val state = viewModel.state.collectAsStateWithLifecycle().value
            val dark = isDarkTheme(state.settings.theme)
            // Keep status/navigation bar icons readable in both themes.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
                onDispose { }
            }
            AppTheme(state.settings.theme) {
                AppRoot(
                    rawState = state,
                    onFilter = viewModel::setFilter,
                    onHandheldFilter = viewModel::setHandheldFilter,
                    onCompatFilter = viewModel::setCompatFilter,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSettings = viewModel::updateSettings,
                    onRefresh = viewModel::refresh,
                    onResetAll = viewModel::resetAll,
                    submissions = (application as App).submissions,
                )
            }
        }
    }

    // Some controllers report LT/RT (L2/R2, ZL/ZR) only as analog axes. Turn a full press into a button press, unless the
    // controller already sends the buttons itself.
    // Kept per controller: a handheld's built-in pad can send LT/RT as buttons while a Bluetooth pad only sends them as
    // axes; one controller sending buttons used to switch off the axes for every controller.
    private val triggerKeyDevices = HashSet<Int>()
    private val dpadKeyDevices = HashSet<Int>()
    private val triggerDown = BooleanArray(2)
    // Keys whose press woke the screensaver: the rest of that press is ignored.
    private val wakeKeys = HashSet<Int>()

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // Any input keeps the second screen's game panel awake (no screensaver).
        val saver = games.androidports.app.ui.CompanionState
        val saverUp = saver.mainSaverOn || saver.companionSaverOn
        saver.poke()
        // X on a screensaver that names a game (either screen): opens that game. The release is ignored too.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_X && event.action == android.view.KeyEvent.ACTION_DOWN && saverUp && saver.saverGameId != null) {
            saver.openSaverGame()
            wakeKeys += event.keyCode
            return true
        }
        // The screensaver on this screen: a press only wakes it (its release too), it doesn't also do anything.
        if (event.action == android.view.KeyEvent.ACTION_DOWN && saver.mainSaverOn) {
            games.androidports.app.ui.CompanionState.mainSaverOn = false
            wakeKeys += event.keyCode
            return true
        }
        if (event.keyCode in wakeKeys) {
            if (event.action == android.view.KeyEvent.ACTION_UP) wakeKeys -= event.keyCode
            return true
        }
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_L2 || event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_R2) triggerKeyDevices += event.deviceId
        // A real D-pad that sends key presses itself: don't also move from its hat axes.
        if (event.keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_RIGHT) dpadKeyDevices += event.deviceId
        return deliver(event)
    }

    private fun isPadKey(e: android.view.KeyEvent) =
        android.view.KeyEvent.isGamepadButton(e.keyCode) ||
            e.keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_CENTER

    /**
     * Hands a key to the UI. If nothing in the UI holds focus (after a controller connects, after the screen was locked,
     * or after touching the screen), a key would go nowhere; so first get focus back into the UI, then deliver it a
     * moment later.
     */
    private fun deliver(event: android.view.KeyEvent): Boolean {
        if (isPadKey(event)) {
            val ui = window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0)
            // After the screen is touched Android is in "touch mode", where buttons can't take the highlight, and our own
            // stick presses don't take it out of that mode the way a real D-pad press does. Leave touch mode (and give
            // the UI focus back) on the first controller input, then deliver the press a moment later.
            val stuck = ui != null && (ui.isInTouchMode || !ui.hasFocus())
            if (stuck || !PadInput.uiHasFocus) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                    if (stuck) ui?.requestFocusFromTouch()
                    PadInput.wake()
                    val copy = android.view.KeyEvent(event)
                    repeatHandler.postDelayed({ super.dispatchKeyEvent(copy) }, 70)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * LT / RT as 0..1, whichever way this controller reports them: the trigger axes, brake / gas (many Bluetooth pads),
     * or, on pads that have neither, RX / RY (some older PlayStation drivers, whose right stick is on Z / RZ). Each axis
     * is scaled by the range the controller says it uses, so triggers that rest at -1 work too.
     */
    private fun triggerValues(ev: android.view.MotionEvent): Pair<Float, Float> {
        val dev = ev.device
        fun norm(axis: Int): Float {
            val range = dev?.getMotionRange(axis, ev.source) ?: dev?.getMotionRange(axis) ?: return 0f
            val span = range.max - range.min
            return if (span <= 0f) 0f else ((ev.getAxisValue(axis) - range.min) / span).coerceIn(0f, 1f)
        }
        fun has(axis: Int) = dev?.getMotionRange(axis) != null
        val lt = android.view.MotionEvent.AXIS_LTRIGGER; val rt = android.view.MotionEvent.AXIS_RTRIGGER
        val brake = android.view.MotionEvent.AXIS_BRAKE; val gas = android.view.MotionEvent.AXIS_GAS
        var l = maxOf(if (has(lt)) norm(lt) else 0f, if (has(brake)) norm(brake) else 0f)
        var r = maxOf(if (has(rt)) norm(rt) else 0f, if (has(gas)) norm(gas) else 0f)
        if (!has(lt) && !has(brake) && !has(rt) && !has(gas) && has(android.view.MotionEvent.AXIS_RX) && has(android.view.MotionEvent.AXIS_Z)) {
            l = norm(android.view.MotionEvent.AXIS_RX)
            r = norm(android.view.MotionEvent.AXIS_RY)
        }
        return l to r
    }

    /**
     * Dual-screen handhelds: moves PORTAL to the other screen (and the game panel to this one). Opens a new copy of
     * the app's window there, which picks up the same page, and closes this one. False when Android won't allow it.
     */
    fun swapScreens(): Boolean {
        val other = games.androidports.app.ui.CompanionHost.secondDisplay(this) ?: return false
        val intent = android.content.Intent(this, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val am = getSystemService(android.app.ActivityManager::class.java)
            if (am != null && !am.isActivityStartAllowedOnDisplay(this, other.displayId, intent)) return false
        }
        val options = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(other.displayId)
        return runCatching {
            startActivity(intent, options.toBundle())
            finishAndRemoveTask()
            true
        }.getOrElse { games.androidports.app.AppLog.w("Swap", "Couldn't move to display ${other.displayId}: ${it.message}"); false }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Back from the lock screen, a notification shade or another app: make sure the controller can move again.
        if (hasFocus) { stickDir.fill(0); repeatCode = 0; PadInput.wake() }
        // Back in front (the buttons may have been swiped in, or the nav setting changed): tuck them away again.
        if (hasFocus) applyNavButtons()
    }

    /**
     * With Android's 3-button navigation (back / home / recents), the buttons stay out of the way in PORTAL. A swipe
     * in from the bottom edge brings them back for a moment, as does pulling the notification shade down from the top
     * (Android shows them over the shade). Gesture navigation is left alone.
     */
    private fun applyNavButtons() {
        val buttons = runCatching { android.provider.Settings.Secure.getInt(contentResolver, "navigation_mode", 0) != 2 }.getOrDefault(false)
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        if (buttons) {
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        } else {
            c.show(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        }
    }

    private val inputDevices = object : android.hardware.input.InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = PadInput.wake()
        override fun onInputDeviceRemoved(deviceId: Int) {}
        override fun onInputDeviceChanged(deviceId: Int) = PadInput.wake()
    }

    override fun onStart() {
        super.onStart()
        // Back in the app after a while: pick up catalog changes made since (new ports, reports, ratings).
        viewModel.refreshIfStale()
        // Coming back from a game: start the screensaver's idle time over.
        games.androidports.app.ui.CompanionState.poke()
        getSystemService(android.hardware.input.InputManager::class.java)?.registerInputDeviceListener(inputDevices, repeatHandler)
        // Dual-screen handhelds: the game panel on the other screen, while the app is showing.
        games.androidports.app.ui.CompanionHost.start(this)
    }

    override fun onStop() {
        super.onStop()
        getSystemService(android.hardware.input.InputManager::class.java)?.unregisterInputDeviceListener(inputDevices)
        games.androidports.app.ui.CompanionHost.stop(this)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        games.androidports.app.ui.CompanionState.poke()
        // (A touch on the screensaver is handled by the screensaver itself: anywhere hides it, its game name opens it.)
        // Pull-to-refresh only follows a finger (see StickNoRefresh).
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> PadInput.touching = true
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> PadInput.touching = false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) && ev.action == android.view.MotionEvent.ACTION_MOVE) {
            games.androidports.app.ui.CompanionState.poke()
            // A stick nudge wakes the screensaver on this screen without also moving the selector.
            if (games.androidports.app.ui.CompanionState.mainSaverOn) {
                games.androidports.app.ui.CompanionState.mainSaverOn = false
                return true
            }
            if (ev.deviceId !in triggerKeyDevices) {
                val (l, r) = triggerValues(ev)
                trigger(0, l, android.view.KeyEvent.KEYCODE_BUTTON_L2, ev)
                trigger(1, r, android.view.KeyEvent.KEYCODE_BUTTON_R2, ev)
            }
            // The left stick and the hat move the selector like the D-pad. Handled here (and not passed on) because
            // Android's own version has a sluggish start. The right stick scrolls the page (see [rightStick]).
            sticks(ev)
            rightStick(ev.getAxisValue(android.view.MotionEvent.AXIS_Z), ev.getAxisValue(android.view.MotionEvent.AXIS_RZ))
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // One direction per source (0 = left stick, 1 = hat); 0 = centred, else a KEYCODE_DPAD_*.
    private val stickDir = IntArray(2)
    private val repeatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var repeatCode = 0
    private var repeatDevice = 0
    private val repeater = object : Runnable {
        override fun run() {
            if (repeatCode == 0) return
            sendDpad(repeatCode, repeatDevice)
            repeatHandler.postDelayed(this, 110)
        }
    }

    private fun sticks(ev: android.view.MotionEvent) {
        val axes = listOf(
            android.view.MotionEvent.AXIS_X to android.view.MotionEvent.AXIS_Y,
            android.view.MotionEvent.AXIS_HAT_X to android.view.MotionEvent.AXIS_HAT_Y,
        )
        axes.forEachIndexed { i, (ax, ay) ->
            if (i == 1 && ev.deviceId in dpadKeyDevices) return@forEachIndexed
            val x = ev.getAxisValue(ax)
            val y = ev.getAxisValue(ay)
            val held = stickDir[i]
            // A little give: a push past 50% starts a move, it has to come back under 30% to stop.
            val push = maxOf(kotlin.math.abs(x), kotlin.math.abs(y))
            // Angle off level: 0° = straight left/right, 90° = straight up/down. Left/right wins up to the limit.
            val angle = Math.toDegrees(kotlin.math.atan2(kotlin.math.abs(y), kotlin.math.abs(x)).toDouble()).toFloat()
            val limit = if (i == 0 && PadInput.horizontalBias) 40f else 45f
            fun sideways(a: Float) = if (x > 0) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT
            fun upDown() = if (y > 0) android.view.KeyEvent.KEYCODE_DPAD_DOWN else android.view.KeyEvent.KEYCODE_DPAD_UP
            val heldSideways = held == android.view.KeyEvent.KEYCODE_DPAD_LEFT || held == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
            val dir = when {
                held == 0 -> when {
                    push < 0.5f -> 0
                    angle <= limit -> sideways(angle)
                    else -> upDown()
                }
                push < 0.3f -> 0
                // Already moving one way: only a firm, clear push the other way (well past the diagonal) changes it. Before,
                // a stick springing back to the middle at a slant crossed into up/down on its way and moved the
                // highlight off the row by itself.
                heldSideways && angle > limit + 12f && push >= 0.5f -> upDown()
                !heldSideways && angle < limit - 12f && push >= 0.5f -> sideways(angle)
                heldSideways -> sideways(angle).takeIf { push >= 0.5f } ?: held
                else -> upDown().takeIf { push >= 0.5f } ?: held
            }
            if (dir == stickDir[i]) return@forEachIndexed
            stickDir[i] = dir
            repeatHandler.removeCallbacks(repeater)
            if (dir == 0) {
                if (repeatCode != 0 && stickDir.all { it == 0 }) repeatCode = 0
                return@forEachIndexed
            }
            // Move straight away, then repeat while held.
            sendDpad(dir, ev.deviceId)
            repeatCode = dir; repeatDevice = ev.deviceId
            repeatHandler.postDelayed(repeater, 380)
        }
    }

    private fun sendDpad(code: Int, deviceId: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        deliver(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, code, 0, 0, deviceId, 0, 0, android.view.InputDevice.SOURCE_DPAD))
        deliver(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, code, 0, 0, deviceId, 0, 0, android.view.InputDevice.SOURCE_DPAD))
    }

    // ---- Right stick: smooth page scrolling, unless something on screen claims it (the cover flow).
    private var rsX = 0f
    private var rsY = 0f
    private var scrolling = false
    private var lastFrame = 0L

    private fun rightStick(x: Float, y: Float) {
        val dead = 0.18f
        rsX = if (kotlin.math.abs(x) < dead) 0f else x
        rsY = if (kotlin.math.abs(y) < dead) 0f else y
        if (PadInput.rightStick?.invoke(rsX, rsY) == true) return
        if (rsY != 0f && !scrolling) {
            scrolling = true
            lastFrame = 0L
            android.view.Choreographer.getInstance().postFrameCallback(scrollFrame)
        }
    }

    private val scrollFrame = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (rsY == 0f || PadInput.rightStick?.invoke(rsX, rsY) == true) {
                scrolling = false
                // Let pull-to-refresh work again once the stick has been let go for a moment.
                repeatHandler.postDelayed({ if (!scrolling) PadInput.stickScrolling = false }, 350)
                return
            }
            val dt = if (lastFrame == 0L) 1f / 60f else ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
            lastFrame = frameTimeNanos
            // Unhurried: up to about 900 dp a second at full tilt, gentler near the centre.
            val density = resources.displayMetrics.density
            PadInput.stickScrolling = true
            val speed = 910f * density * kotlin.math.abs(rsY).let { it * it } * kotlin.math.sign(rsY)
            scrollBy(speed * dt)
            PadInput.stickScrolled = true
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private var glides = 0

    /** Scrolls the page by [px] over a few frames, smoothly, without moving the highlight. */
    private fun glide(px: Float) {
        val frames = 12
        var i = 0
        var done = 0f
        // Counts as controller scrolling, so going past the top never pulls down to refresh.
        PadInput.stickScrolling = true
        glides++
        val cb = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                i++
                // Ease out: most of the distance early on.
                val t = i / frames.toFloat()
                val target = px * (1f - (1f - t) * (1f - t))
                scrollBy(target - done)
                done = target
                if (i < frames) android.view.Choreographer.getInstance().postFrameCallback(this)
                else {
                    val mine = glides
                    repeatHandler.postDelayed({ if (glides == mine && !scrolling) PadInput.stickScrolling = false }, 350)
                }
            }
        }
        android.view.Choreographer.getInstance().postFrameCallback(cb)
    }

    /** Scrolls whatever list is in the middle of the screen, the way a mouse wheel would, without moving the highlight. */
    private fun scrollBy(px: Float) {
        val decor = window.decorView
        val factor = android.view.ViewConfiguration.get(this).scaledVerticalScrollFactor.takeIf { it > 0f } ?: 64f
        val now = android.os.SystemClock.uptimeMillis()
        val props = arrayOf(android.view.MotionEvent.PointerProperties().apply { id = 0; toolType = android.view.MotionEvent.TOOL_TYPE_MOUSE })
        val coords = arrayOf(android.view.MotionEvent.PointerCoords().apply {
            this.x = decor.width / 2f
            this.y = decor.height * 0.6f
            // Wheel up is positive, so scrolling the page down is negative.
            setAxisValue(android.view.MotionEvent.AXIS_VSCROLL, -px / factor)
        })
        val ev = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_SCROLL, 1, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_MOUSE, 0)
        super.dispatchGenericMotionEvent(ev)
        ev.recycle()
    }

    private fun trigger(i: Int, value: Float, code: Int, ev: android.view.MotionEvent) {
        val press = if (triggerDown[i]) value > 0.3f else value > 0.7f
        if (press == triggerDown[i]) return
        triggerDown[i] = press
        val action = if (press) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP
        val now = android.os.SystemClock.uptimeMillis()
        deliver(android.view.KeyEvent(now, now, action, code, 0, 0, ev.deviceId, 0, 0, android.view.InputDevice.SOURCE_GAMEPAD))
    }

    override fun onResume() {
        super.onResume()
        ApkInstaller.host = java.lang.ref.WeakReference(this)
        applyNavButtons()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ApkInstaller.REQ_INSTALL) ApkInstaller.onInstallerResult(this)
    }

    override fun onPause() {
        super.onPause()
        repeatHandler.removeCallbacks(repeater); repeatCode = 0; stickDir.fill(0); rsX = 0f; rsY = 0f
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        LaunchRequest.fromIntent(intent)
    }
}

/** A page to open, asked for by a notification (e.g. port updates → Library). */
object LaunchRequest {
    var tab by androidx.compose.runtime.mutableStateOf<String?>(null)
    fun fromIntent(i: android.content.Intent?) {
        i?.getStringExtra(PortUpdates.EXTRA_OPEN)?.let { tab = it; i.removeExtra(PortUpdates.EXTRA_OPEN) }
    }
}
