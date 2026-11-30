package games.androidports.app.ui

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.animation.togetherWith
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.compose.AsyncImage
import games.androidports.app.Potato
import games.androidports.app.ThemeMode
import games.androidports.core.Catalog
import games.androidports.core.Game
import games.androidports.core.platformGroups

/*
 * The second screen on dual-screen handhelds (AYN Thor, Retroid Pocket Duo, Anbernic RG DS...): while PORTAL is open,
 * the other screen shows the game that has the selector (name, status, ratings, recent compatibility reports, Play and
 * Full Details), and after a minute without input a screensaver of random games. It's touch only: the controller keeps
 * driving the main screen.
 */

/** What the second screen shows, kept up to date by the app's root. Read as Compose state from the second screen. */
object CompanionState {
    var catalog by mutableStateOf<Catalog?>(null)
    /** The game to show: the one with the selector, or the open game page. Kept when nothing has the selector. */
    var gameId by mutableStateOf<String?>(null)
    var installed by mutableStateOf<Map<String, String>>(emptyMap())
    var theme by mutableStateOf(ThemeMode.Dark)
    /**
     * Until setup is finished (or skipped) the second screen only shows the background, and the screensaver's idle
     * time doesn't count: it starts from zero the moment setup ends.
     */
    private var setupDoneState by mutableStateOf(true)
    var setupDone: Boolean
        get() = setupDoneState
        set(v) {
            if (!v || !setupDoneState) poke()
            setupDoneState = v
        }
    var animatedBackground by mutableStateOf(true)
    var screensaver by mutableStateOf(games.androidports.app.ScreensaverStyle.GameArt)
    /** Opens a game's page on the main screen. */
    var onOpenGame: ((String) -> Unit)? = null

    /** When the last button press, stick move or touch happened (uptime ms), on either screen. */
    @Volatile var lastInput = SystemClock.uptimeMillis()
    fun poke() { lastInput = SystemClock.uptimeMillis() }

    /** Whether this device has a second screen (found when the app starts). */
    var hasSecondScreen by mutableStateOf(false)

    /** How long without input before the screensaver (Settings); 0 = never. */
    var timeoutMs by mutableStateOf(60_000L)

    /** Settings › Screensaver › Test: show it now, until the next input. */
    @Volatile var testAt = 0L
    fun test() { testAt = SystemClock.uptimeMillis() }

    /** True while the screensaver covers the app's own screen (no second screen in use); input then only wakes it. */
    var mainSaverOn by mutableStateOf(false)

    /** True while the second screen shows its screensaver. */
    @Volatile var companionSaverOn = false

    /** The game a screensaver currently names ("SELECT GAME"), so the controller's X can open it. */
    @Volatile var saverGameId: String? = null

    /** A controller is connected (shows the X button on the screensavers), and its button style. */
    var gamepad by mutableStateOf(false)
    var padStyle by mutableStateOf(games.androidports.app.ControllerStyle.Xbox)
    /** The button look chosen for that style (Color, Mono or Light), so the screensaver's X matches the rest of the app. */
    var padTone by mutableStateOf(games.androidports.app.ButtonTone.Color)

    /** Opens the game the screensaver names, and puts the screensaver away. */
    fun openSaverGame(id: String? = saverGameId): Boolean {
        val g = id ?: return false
        poke()
        mainSaverOn = false
        onOpenGame?.invoke(g)
        return true
    }

    /** Whether the screensaver should be up now, from the time since the last input and the Test button. */
    fun saverDue(): Boolean {
        if (!setupDone) poke()
        val idle = SystemClock.uptimeMillis() - lastInput
        val t = testAt
        // Testing: shown straight away, until a press or touch that comes after the Test press itself.
        val testing = t > 0L && lastInput <= t + 700L
        if (t > 0L && !testing) testAt = 0L
        return testing || (timeoutMs > 0L && idle >= timeoutMs)
    }
}

/** Shows and hides the second screen's window with the app. */
object CompanionHost {
    private var presentation: CompanionPresentation? = null
    private var activity: ComponentActivity? = null
    private var enabled = true
    private var started = false

    /** True while the second screen shows the app's panel (then the screensaver lives there, not on the main screen). */
    var showing by mutableStateOf(false)
        private set

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) {}
    }

    /** The other built-in screen, if this device has one (any display but the one the app is on). */
    fun secondDisplay(activity: Activity): Display? {
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
        val own = runCatching { if (android.os.Build.VERSION.SDK_INT >= 30) activity.display?.displayId else activity.windowManager.defaultDisplay.displayId }.getOrNull()
            ?: Display.DEFAULT_DISPLAY
        // A built-in screen only: not a TV, a cast or a screen recording's virtual display.
        val external = Regex("hdmi|wireless|wifi|virtual|overlay|cast|\\bdp\\b|usb", RegexOption.IGNORE_CASE)
        fun builtIn(d: Display) = d.displayId != own && d.isValid && (d.flags and Display.FLAG_PRIVATE) == 0 && !external.containsMatchIn(d.name ?: "")
        return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull(::builtIn) ?: dm.displays.firstOrNull(::builtIn)
    }

    /** True when this device has a second screen (Settings only offers the switch then). */
    fun available(activity: Activity?): Boolean = activity != null && secondDisplay(activity) != null

    fun start(activity: ComponentActivity) {
        this.activity = activity
        started = true
        (activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.registerDisplayListener(listener, null)
        refresh()
    }

    fun stop(activity: ComponentActivity) {
        if (this.activity !== activity) return
        started = false
        (activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.unregisterDisplayListener(listener)
        dismiss()
        this.activity = null
    }

    fun setEnabled(on: Boolean) {
        if (enabled == on) return
        enabled = on
        refresh()
    }

    private fun refresh() {
        val a = activity
        if (a == null || !started || !enabled || a.isFinishing) { dismiss(); return }
        val display = secondDisplay(a)
        if (display == null) { dismiss(); return }
        if (presentation?.display?.displayId == display.displayId && presentation?.isShowing == true) return
        dismiss()
        presentation = runCatching { CompanionPresentation(a, display).also { it.show() } }
            .onFailure { games.androidports.app.AppLog.w("Companion", "Couldn't show on display ${display.displayId}: ${it.message}") }
            .getOrNull()
        showing = presentation != null
    }

    private fun dismiss() {
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        showing = false
    }
}

/** The window on the second screen. It lives with the app's own screen (its lifecycle is the activity's). */
private class CompanionPresentation(private val owner: ComponentActivity, display: Display) : Presentation(owner, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Touch only: this window never takes the keyboard / controller focus, so after a tap down here the controller
        // still drives the app's own screen (B goes back a page there instead of out to Android's home screen).
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        // ...but still stacked like a window that works with the keyboard, so a keyboard pinned to this screen (Retroid
        // Pocket Duo) opens on top of it. A not-focusable window is otherwise placed above the keyboard: it covered the
        // keyboard the moment it opened, which looked like the keyboard popping up and vanishing.
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        // The keyboard covers the bottom of this screen rather than squeezing the panel up.
        window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { AppTheme(CompanionState.theme) { CompanionContent() } }
        }
        window?.decorView?.let { d ->
            d.setViewTreeLifecycleOwner(owner)
            d.setViewTreeSavedStateRegistryOwner(owner)
        }
        setContentView(view)
    }

    // A touch here counts as activity too (it wakes the panel from the screensaver).
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        CompanionState.poke()
        return super.dispatchTouchEvent(ev)
    }

    // If a key or stick event still lands here, hand it to the app's own screen.
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = owner.dispatchKeyEvent(event)
    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean = owner.dispatchGenericMotionEvent(ev)
}

private const val SLIDE_MS = 15_000L

@Composable
private fun CompanionContent() {
    val catalog = CompanionState.catalog
    val game = CompanionState.gameId?.let { id -> catalog?.game(id) }
    // Idle for a minute: the screensaver. Any input (either screen) brings the panel back.
    var saver by remember { mutableStateOf(false) }
    val style = CompanionState.screensaver
    LaunchedEffect(Unit) {
        while (true) {
            // The time only starts counting once setup is finished (setup time never counts as idle).
            saver = CompanionState.saverDue()
            CompanionState.companionSaverOn = saver
            kotlinx.coroutines.delay(if (saver) 250 else 1000)
        }
    }
    Box(Modifier.fillMaxSize()) {
        // The app's slowly drifting purple glow (the simpler one in Potato Mode) behind everything.
        AnimatedBackground(CompanionState.animatedBackground, Modifier.fillMaxSize(), simple = Potato.on)
        // During setup: just the background, dimmed so the eye goes to the setup window on the main screen.
        if (!CompanionState.setupDone) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        if (catalog == null || !CompanionState.setupDone) return@Box
        // The screensaver only ever comes after the set time without input (never straight after setup). Until a game is
        // chosen, just the background.
        Crossfade(if (saver) 0 else if (game != null) 1 else 2, animationSpec = tween(1500), label = "companionMode") { mode ->
            when (mode) {
                0 -> SaverOf(style, catalog)
                1 -> game?.let { GamePanel(catalog, it) }
                else -> Unit
            }
        }
    }
}

@Composable
private fun SaverOf(style: games.androidports.app.ScreensaverStyle, catalog: Catalog) = when (style) {
    games.androidports.app.ScreensaverStyle.CoverWall -> CoverWallSaver(catalog)
    games.androidports.app.ScreensaverStyle.FallingCovers -> FallingCoversSaver(catalog)
    games.androidports.app.ScreensaverStyle.Pipes -> PipesSaver()
    games.androidports.app.ScreensaverStyle.Starfield -> StarfieldSaver()
    else -> Screensaver(catalog)
}

/**
 * The screensaver on the app's own screen, for phones and single-screen handhelds (and dual-screen ones with the
 * second screen off): after the set time without input it fades in over everything. Any press, stick move or touch
 * fades it out again; that input only wakes it (MainActivity swallows it), so it never also presses something.
 */
@Composable
fun MainScreensaver() {
    val catalog = CompanionState.catalog
    val active = !CompanionHost.showing && CompanionState.setupDone && catalog != null
    LaunchedEffect(active) {
        if (!active) { CompanionState.mainSaverOn = false; return@LaunchedEffect }
        while (true) {
            CompanionState.mainSaverOn = CompanionState.saverDue()
            kotlinx.coroutines.delay(if (CompanionState.mainSaverOn) 250 else 1000)
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = active && CompanionState.mainSaverOn,
        enter = androidx.compose.animation.fadeIn(tween(1200)),
        exit = androidx.compose.animation.fadeOut(tween(450)),
    ) {
        // A tap anywhere puts it away; a tap on the game's name opens that game (the name handles its own tap).
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    CompanionState.poke(); CompanionState.mainSaverOn = false
                },
        ) {
            if (catalog != null) SaverOf(CompanionState.screensaver, catalog)
        }
    }
}

// ------------------------------------------------------------------ Game panel

@Composable
private fun GamePanel(catalog: Catalog, g: Game) {
    val context = LocalContext.current
    val ap = LocalAp.current
    // The RG DS's small 640 x 480 screen: no stat tiles.
    val compact = LocalConfiguration.current.screenHeightDp < 380
    val pkg = CompanionState.installed[g.id]
    val reports = remember(catalog, g.id) {
        catalog.reports.filter { it.gameId == g.id }.sortedByDescending { it.submitted ?: "" }.take(3)
    }
    // Everything but the buttons scrolls with a finger (the buttons stay at the bottom).
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CoverImage(g, catalog.imageUrl(g.cover), contentDescription = g.name, contentScale = ContentScale.Crop,
                modifier = Modifier.height(if (compact) 132.dp else 128.dp).aspectRatio(3f / 4.1f).clip(RoundedCornerShape(6.dp)).background(Color(0x33000000)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(g.name, fontWeight = FontWeight.Black, fontSize = 25.sp, lineHeight = 28.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                g.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 15.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    statusLabel(g)?.let { (label, color) -> StatusPill(label, color, slot = "companion") }
                    g.platformGroups().firstOrNull()?.let { Tag(games.androidports.core.prettyLabel(it)) }
                }
            }
        }
        if (!compact) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tile = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(ap.cardBg).padding(vertical = 10.dp)
            val count = g.stats.reviewCount.toInt()
            val stars = g.stats.communityRating?.takeIf { count > 0 && it > 0 }
            Stat(tile, if (stars != null) "★ ${"%.1f".format(stars)}" else "—", if (count == 1) "1 rating" else "$count ratings", StarGold)
            val all = catalog.reports.count { it.gameId == g.id }
            Stat(tile, "$all", if (all == 1) "report" else "reports", ap.text)
            // Same rule as the game page's third tile: the game files' system for ports that need them, else the
            // Android version.
            if (g.port.readyToRun == false) {
                val console = (g.port.gameFilesSystem.firstOrNull { it.isNotBlank() } ?: g.platformGroups().firstOrNull()?.let { games.androidports.core.prettyLabel(it) })
                    ?.let { n -> listOf("Nintendo ", "Sony ", "Microsoft ", "Sega ").fold(n) { a, b -> if (a.length > b.length + 2) a.removePrefix(b) else a } }
                    // "PC (Microsoft Windows)" → "PC": the part in brackets doesn't fit a tile.
                    ?.let { n -> n.substringBefore(" (").trim().ifEmpty { n } }
                Stat(tile, console ?: "Game Files", if (console != null) "game files" else "required", ap.text)
            } else {
                val minAndroid = g.port.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }
                Stat(tile, minAndroid?.let { "$it+" } ?: "Any", "Android", ap.text)
            }
        }
        // Port details: a two-column table, the same rows in the same places for every port ("—" where a port doesn't
        // say), so switching games never shuffles them around (fewer rows on the small RG DS screen).
        val details = remember(g.id) { portDetails(g) }.take(if (compact) 4 else 8)
        run {
            Text("PORT DETAILS", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = AccentSoft)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ap.cardBg).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                details.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { (k, v) -> DetailCell(k, v, Modifier.weight(1f)) }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }
        Text(if (reports.size == 1) "LATEST REPORT" else "LATEST REPORTS", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = AccentSoft)
        if (reports.isEmpty()) Text("No compatibility reports yet.", fontSize = 14.sp, color = Muted)
        reports.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ap.cardBg).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.deviceName ?: "Unknown device", fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    r.notes?.takeIf { it.isNotBlank() }?.let { Text(it.replace('\n', ' '), fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                val c = ratingColor(r.rating)
                Text(r.rating, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c, modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
      }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(12.dp)
            if (pkg != null) Box(
                Modifier.weight(1f).height(42.dp).clip(shape).background(ButtonBrush).clickable { context.launchApp(pkg) },
                contentAlignment = Alignment.Center,
            ) { Text("Play", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            Box(
                Modifier.weight(1f).height(42.dp).clip(shape).border(1.dp, ap.outline, shape).clickable { CompanionState.onOpenGame?.invoke(g.id) },
                contentAlignment = Alignment.Center,
            ) { Text("Full Details", fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
    }
}

/**
 * The port's details for the second screen's table, as label to value: always the same eight rows in the same order,
 * with "—" where the port doesn't say.
 */
private fun portDetails(g: Game): List<Pair<String, String>> {
    val p = g.port
    val none = "—"
    fun list(xs: List<String>) = xs.filter { it.isNotBlank() }.take(2).joinToString(", ") { games.androidports.core.prettyLabel(it) }.ifBlank { null }
    val storage = p.requirements.storageGb?.takeIf { it > 0 }?.let { gb ->
        if (gb < 1) "${(gb * 1000).toInt()} MB" else "${"%.1f".format(gb).removeSuffix(".0")} GB"
    }
    return listOf(
        "Type" to (p.type?.takeIf { it.isNotBlank() }?.let { games.androidports.core.prettyLabel(it) } ?: none),
        "Controls" to (list(p.controllerSupport) ?: none),
        "Android" to (p.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }?.let { "$it+" } ?: none),
        "RAM" to (p.requirements.minRam?.takeIf { it.isNotBlank() }?.let { "$it+" } ?: none),
        "Storage" to (storage ?: none),
        "CPU" to (list(p.requirements.cpuArchitectures) ?: none),
        "Price" to if (g.pricing.isFree || g.pricing.price <= 0.0) "Free" else "$" + "%.2f".format(g.pricing.price),
        "Dual screen" to (p.dualScreen?.takeIf { it.isNotBlank() } ?: none),
    )
}

/** One label / value pair in the port details table: label on the left, value on the right. */
@Composable
private fun DetailCell(label: String, value: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Muted, maxLines = 1)
        Text(
            value, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
    }
}

@Composable
private fun Stat(modifier: Modifier, big: String, small: String, color: Color) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Centred even when too long for the tile (it ends in "…" instead of running off to one side).
        Text(
            big, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        )
        Text(
            small, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        )
    }
}

// ------------------------------------------------------------------ Screensaver

/**
 * Random games' art, a new one every 10 seconds (cross-fading, drifting slowly unless Potato Mode is on), with the name
 * at the bottom: tap it to open that game on the main screen. A small ring in the corner fills up before each change.
 */
@Composable
private fun Screensaver(catalog: Catalog) {
    val pool = remember(catalog) { catalog.games.filter { (it.fanArt ?: it.screenshot) != null } }
    if (pool.isEmpty()) return
    var cur by remember { mutableStateOf(pool.random()) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            ring.snapTo(0f)
            ring.animateTo(1f, tween(SLIDE_MS.toInt(), easing = LinearEasing))
            cur = if (pool.size > 1) pool.filter { it.id != cur.id }.random() else cur
        }
    }
    val potato = Potato.on
    val drift = if (potato) null else rememberInfiniteTransition(label = "saverDrift").animateFloat(
        0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Reverse), label = "saverDriftT",
    )
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Crossfade(cur, animationSpec = tween(if (potato) 1300 else 2400), label = "saverArt") { g ->
            AsyncImage(
                model = catalog.imageUrl(g.fanArt ?: g.screenshot), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val t = drift?.value ?: 0f
                    val s = 1.04f + 0.06f * t
                    scaleX = s; scaleY = s
                    translationX = (t - 0.5f) * size.width * 0.03f
                    translationY = -t * size.height * 0.01f
                },
            )
        }
        // Darker toward the bottom (and dims the art overall, kinder to OLED screens).
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.5f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.75f))))
        SaverName(cur, Modifier.align(Alignment.BottomCenter))
        SaverTimer(ring, Modifier.align(Alignment.BottomEnd))
    }
}

/** The game's name at the bottom of a game screensaver, "SELECT GAME" under it: tap it to open that game. */
@Composable
private fun SaverName(cur: Game, modifier: Modifier = Modifier) {
    // Always centred (old and new names cross-fade on the same centre line) and above everything else.
    androidx.compose.animation.AnimatedContent(
        cur,
        transitionSpec = { androidx.compose.animation.fadeIn(tween(1450)) togetherWith androidx.compose.animation.fadeOut(tween(1450)) },
        contentAlignment = Alignment.Center,
        label = "saverName",
        modifier = modifier.zIndex(100f).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 22.dp).wrapContentWidth(Alignment.CenterHorizontally),
    ) { g ->
        Column(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0x990D0B14)).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { CompanionState.openSaverGame(g.id) }
                .padding(horizontal = 22.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(g.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // With a controller: X opens it (MainActivity).
                if (CompanionState.gamepad) PadGlyph(games.androidports.app.PadButton.X, CompanionState.padStyle, 16.dp, tone = CompanionState.padTone)
                Text("SELECT GAME", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    // Remembered for the X button while this name is showing.
    androidx.compose.runtime.DisposableEffect(cur.id) {
        CompanionState.saverGameId = cur.id
        onDispose { if (CompanionState.saverGameId == cur.id) CompanionState.saverGameId = null }
    }
}

/** Very subtle timer in the corner, like Home's featured games: fills up before the next game. */
@Composable
private fun SaverTimer(ring: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, modifier: Modifier = Modifier) {
    Box(
        modifier.zIndex(100f).padding(14.dp).size(11.dp).drawBehind {
            val p = ring.value
            val fade = (p * 6.5f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            if (fade <= 0.01f) return@drawBehind
            val stroke = 1.8.dp.toPx()
            val inset = stroke / 2f
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.22f * fade), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(Color.White.copy(alpha = 0.85f * fade), -90f, 360f * p, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        },
    )
}

/**
 * Cover Wall: a tilted wall of game covers scrolling slowly upward, dimmed, with one cover at a time lit up (bigger,
 * full brightness, a white outline and a soft glow) and its name at the bottom to open it. A new cover near the middle
 * lights up every 15 seconds.
 */
@Composable
private fun CoverWallSaver(catalog: Catalog) {
    val pool = remember(catalog) { catalog.games.filter { !it.cover.isNullOrBlank() }.shuffled() }
    if (pool.isEmpty()) return
    val clock = rememberClock()
    val ring = remember { Animatable(0f) }
    // The lit cover, as its (row, column) on the endless wall.
    var hot by remember { mutableStateOf(-1 to -1) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val tilt = -14f
        // The wall is a square big enough to cover the screen at any tilt.
        val side = kotlin.math.hypot(w, h) * 1.04f
        val cols = if (w > h) 9 else 6
        val gap = side * 0.012f
        val tileW = (side - gap * (cols + 1)) / cols
        val tileH = tileW * 4f / 3f
        val pitch = tileH + gap
        val rowsVisible = (side / pitch).toInt() + 3
        val secPerRow = 9f
        fun scroll() = clock.value / secPerRow * pitch
        fun gameAt(r: Int, c: Int) = pool[(((r.toLong() * cols + c) % pool.size + pool.size) % pool.size).toInt()]
        val firstRow by remember(pitch) { androidx.compose.runtime.derivedStateOf { kotlin.math.floor(clock.value / secPerRow).toInt() - 1 } }
        // Where a cell sits on screen, from the centre (the wall turned by the tilt).
        fun screenPos(r: Int, c: Int): Offset {
            val x = gap + c * (tileW + gap) + tileW / 2f - side / 2f
            val y = gap + r * pitch - scroll() + tileH / 2f - side / 2f
            val a = Math.toRadians(tilt.toDouble())
            val cs = kotlin.math.cos(a).toFloat(); val sn = kotlin.math.sin(a).toFloat()
            return Offset(x * cs - y * sn, x * sn + y * cs)
        }
        LaunchedEffect(pitch, cols) {
            var last: String? = null
            while (true) {
                // A cover a little below the middle, so it stays in view as the wall moves up.
                val target = Offset(0f, h * 0.12f)
                val r0 = firstRow
                val near = (r0 until r0 + rowsVisible).flatMap { r -> (0 until cols).map { c -> r to c } }
                    .filter { (r, c) -> (screenPos(r, c) - target).getDistance() < minOf(w, h) * 0.28f && gameAt(r, c).id != last }
                val pick = near.randomOrNull() ?: (r0 + rowsVisible / 2 to cols / 2)
                hot = pick
                last = gameAt(pick.first, pick.second).id
                ring.snapTo(0f)
                ring.animateTo(1f, tween(SLIDE_MS.toInt(), easing = LinearEasing))
            }
        }
        Box(
            Modifier.align(Alignment.Center).requiredSize(with(density) { side.toDp() })
                .graphicsLayer { rotationZ = tilt },
        ) {
            val tileWdp = with(density) { tileW.toDp() }
            val tileHdp = with(density) { tileH.toDp() }
            for (r in firstRow until firstRow + rowsVisible) for (c in 0 until cols) {
                androidx.compose.runtime.key(r, c) {
                    val g = gameAt(r, c)
                    val lit by androidx.compose.animation.core.animateFloatAsState(if (hot == (r to c)) 1f else 0f, tween(1400), label = "wallHot")
                    Box(
                        Modifier
                            .offset { androidx.compose.ui.unit.IntOffset((gap + c * (tileW + gap)).toInt(), (gap + r * pitch - scroll()).toInt()) }
                            .size(tileWdp, tileHdp)
                            .zIndex(if (lit > 0f) 1f else 0f)
                            .graphicsLayer {
                                val s = 1f + 0.14f * lit
                                scaleX = s; scaleY = s
                                alpha = 0.32f + 0.68f * lit
                            }
                            .drawBehind {
                                if (lit > 0.01f) {
                                    // A soft glow around the lit cover: rings that grow outward and fade to nothing.
                                    // It fades in together with the cover. Two things used to hold it back until the very end:
                                    // it's very faint to begin with, and the cover's own fade (the layer's alpha above) was
                                    // applied to it a second time, so it grew with the square of the fade. So: the layer's alpha
                                    // is divided back out, and the ramp is eased so it's already showing at half way.
                                    val glowIn = 1f - (1f - lit) * (1f - lit)
                                    val glowAlpha = 0.07f * glowIn / (0.32f + 0.68f * lit)
                                    val steps = 14
                                    val reach = 18.dp.toPx()
                                    for (k in 1..steps) {
                                        val f = k / steps.toFloat()
                                        val o = reach * f
                                        val a = glowAlpha * (1f - f) * (1f - f)
                                        drawRoundRect(
                                            Color.White.copy(alpha = a),
                                            topLeft = Offset(-o, -o), size = Size(size.width + o * 2, size.height + o * 2),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx() + o),
                                            style = Stroke(reach / steps * 1.6f),
                                        )
                                    }
                                }
                            }
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1B1729))
                            .border(2.dp, Color.White.copy(alpha = lit), RoundedCornerShape(6.dp)),
                    ) {
                        CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        // Darker toward the bottom, behind the name.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.1f), 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        val cur = gameAt(hot.first, hot.second)
        if (hot.first != -1 || hot.second != -1) SaverName(cur, Modifier.align(Alignment.BottomCenter))
        SaverTimer(ring, Modifier.align(Alignment.BottomEnd))
    }
}

/**
 * Falling Covers: game covers drifting down like leaves at different depths, small and faint far away, big and bright
 * up close, swaying and turning a little as they fall. Every 15 seconds one of the near covers gets a white outline
 * and its name shows at the bottom to open it.
 */
@Composable
private fun FallingCoversSaver(catalog: Catalog) {
    val pool = remember(catalog) { catalog.games.filter { !it.cover.isNullOrBlank() }.shuffled() }
    if (pool.isEmpty()) return
    val clock = rememberClock()
    val ring = remember { Animatable(0f) }
    val count = if (Potato.on) 11 else 18
    // Each cover: depth (0.35 far .. 1 near), where across, its own start in the fall, sway phase. Far ones drawn first.
    class Leaf(val z: Float, val x: Float, val start: Float, val ph: Float, val slot: Int)
    val leaves = remember(count) {
        val rnd = kotlin.random.Random(SystemClock.uptimeMillis())
        List(count) { i -> Leaf(0.35f + 0.65f * ((i * 0.618f) % 1f), (i * 0.381f + rnd.nextFloat() * 0.12f) % 1f, rnd.nextFloat(), rnd.nextFloat() * 6.28f, i) }
            .sortedBy { it.z }
    }
    var hot by remember { mutableStateOf<Pair<Int, Long>?>(null) } // (slot, which fall)
    var hotGame by remember { mutableStateOf<Game?>(null) }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14082A), Color(0xFF07030F)))),
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val baseW = minOf(w, h) * 0.30f
        fun leafW(l: Leaf) = baseW * l.z
        // A full fall: from just above the screen to just below it; near covers fall faster (about 24s), far ones slower.
        fun span(l: Leaf) = h + leafW(l) * 1.4f * 2f
        fun fallSec(l: Leaf) = 24f / l.z
        fun progress(l: Leaf, t: Float) = t / fallSec(l) + l.start
        fun cycle(l: Leaf, t: Float) = kotlin.math.floor(progress(l, t)).toLong()
        fun gameOf(l: Leaf, cyc: Long) = pool[((l.slot * 7919L + cyc * 104729L) % pool.size).toInt().let { if (it < 0) it + pool.size else it }]
        fun yOf(l: Leaf, t: Float) = (progress(l, t) % 1f) * span(l) - leafW(l) * 1.4f
        LaunchedEffect(w, h) {
            var last: String? = null
            while (true) {
                // The nearest cover that's still in the top half, so it stays in view a while.
                val t = clock.value
                val pick = leaves.filter { it.z > 0.7f }.filter { val y = yOf(it, t); y > 0f && y < h * 0.45f }
                    .filter { gameOf(it, cycle(it, t)).id != last }.maxByOrNull { it.z }
                if (pick != null) {
                    val cyc = cycle(pick, t)
                    hot = pick.slot to cyc
                    hotGame = gameOf(pick, cyc)
                    last = hotGame?.id
                    ring.snapTo(0f)
                    ring.animateTo(1f, tween(SLIDE_MS.toInt(), easing = LinearEasing))
                } else kotlinx.coroutines.delay(500)
            }
        }
        leaves.forEach { l ->
            // Only changes (and recomposes) when this cover starts a new fall, with a new game.
            val cyc by remember(l, w, h) { androidx.compose.runtime.derivedStateOf { cycle(l, clock.value) } }
            val g = gameOf(l, cyc)
            val lit by androidx.compose.animation.core.animateFloatAsState(if (hot == (l.slot to cyc)) 1f else 0f, tween(900), label = "leafHot")
            val wdp = with(density) { leafW(l).toDp() }
            Box(
                Modifier
                    .offset {
                        val t = clock.value
                        androidx.compose.ui.unit.IntOffset((l.x * (w - leafW(l))).toInt(), yOf(l, t).toInt())
                    }
                    .size(wdp, wdp * 4f / 3f)
                    .zIndex(l.z + lit)
                    .graphicsLayer {
                        alpha = 0.25f + 0.65f * l.z + 0.1f * lit
                        val s = 1f + 0.08f * lit
                        scaleX = s; scaleY = s
                    }
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1B1729))
                    .border(2.dp, Color.White.copy(alpha = lit), RoundedCornerShape(6.dp)),
            ) {
                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // Far covers sink into the dark a little more.
                if (l.z < 0.99f) Box(Modifier.fillMaxSize().background(Color(0xFF07030F).copy(alpha = (1f - l.z) * 0.45f)))
            }
        }
        Box(Modifier.fillMaxSize().zIndex(50f).background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        hotGame?.let { SaverName(it, Modifier.align(Alignment.BottomCenter)) }
        SaverTimer(ring, Modifier.align(Alignment.BottomEnd))
    }
}


// ------------------------------------------------------------------ Other screensavers

/** Runs a redraw every frame (about 30 a second in Potato Mode) and gives the time in seconds. */
@Composable
private fun rememberClock(): androidx.compose.runtime.State<Float> {
    val t = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = androidx.compose.runtime.withFrameNanos { it }
        var last = start
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            if (Potato.on && now - last < 33_000_000L) continue
            last = now
            t.floatValue = (now - start) / 1e9f
        }
    }
    return t
}

/** A point in the pipes' world, and the same seen from the camera. */
private class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = kotlin.math.sqrt(dot(this))
    fun norm() = len().let { if (it > 0f) this * (1f / it) else this }
}

/**
 * Pipes: shiny 3D pipes growing through space, one straight run at a time, with a ball at every bend, in several
 * colours; when the space is full they fade and start again. Each pipe is a real tube: its surface is lit by a light
 * from the upper left (soft diffuse shading plus a bright highlight), seen through a perspective camera that looks
 * into the grid at an angle, nearer parts drawn over farther ones. Growth is slow and calm.
 */
@Composable
private fun PipesSaver() {
    class Seg(val a: V3, val b: V3, val color: Color, val ballAtA: Boolean, val pipe: Int, val dir: Int)
    val n = 10
    val segs = remember { mutableListOf<Seg>() }
    // Growth of the newest segment (0..1), so pipes extend smoothly instead of jumping a block at a time.
    val grow = remember { Animatable(1f) }
    var tick by remember { mutableStateOf(0) }
    val fade = remember { Animatable(1f) }
    val palette = remember { listOf(Color(0xFF4FA3B8), Color(0xFFF2BE3C), Color(0xFFE8622A), Color(0xFFD9D9D9), Color(0xFF5DBB63), Color(0xFFC94CB5), Color(0xFF4F7CE0)) }
    LaunchedEffect(Unit) {
        val rnd = kotlin.random.Random(SystemClock.uptimeMillis())
        val used = HashSet<Int>()
        fun key(p: IntArray) = (p[0] * n + p[1]) * n + p[2]
        val dirs = listOf(intArrayOf(1, 0, 0), intArrayOf(-1, 0, 0), intArrayOf(0, 1, 0), intArrayOf(0, -1, 0), intArrayOf(0, 0, 1), intArrayOf(0, 0, -1))
        fun v(p: IntArray) = V3(p[0] - (n - 1) / 2f, p[1] - (n - 1) / 2f, p[2] - (n - 1) / 2f)
        val stepMs = if (Potato.on) 520 else 300 // about 5x calmer than before
        while (true) {
            used.clear(); segs.clear(); fade.snapTo(1f)
            var pipes = 0
            var tries = 0
            while (pipes < 6 && tries < 200) {
                tries++
                var p = IntArray(3) { rnd.nextInt(n) }
                if (key(p) in used) continue
                used += key(p)
                val color = palette[(pipes + rnd.nextInt(palette.size)) % palette.size]
                var dir = dirs[rnd.nextInt(6)]
                var first = true
                var length = 0
                while (length < 70) {
                    val turns = dirs.filter { d -> !(d[0] == -dir[0] && d[1] == -dir[1] && d[2] == -dir[2]) && !d.contentEquals(dir) }.shuffled(rnd)
                    val order = if (rnd.nextFloat() < 0.7f) listOf(dir) + turns else turns + listOf(dir)
                    val next = order.firstOrNull { d ->
                        val q = IntArray(3) { p[it] + d[it] }
                        q.all { it in 0 until n } && key(q) !in used
                    } ?: break
                    val q = IntArray(3) { p[it] + next[it] }
                    val bend = first || !next.contentEquals(dir)
                    segs += Seg(v(p), v(q), color, bend, pipes, dirs.indexOf(next))
                    used += key(q)
                    p = q; dir = next; first = false; length++
                    tick++
                    grow.snapTo(0f)
                    grow.animateTo(1f, tween(stepMs, easing = LinearEasing))
                }
                pipes++
            }
            kotlinx.coroutines.delay(4000)
            fade.animateTo(0f, tween(2500))
        }
    }
    val clock = rememberClock()
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().background(Color.Black).graphicsLayer { alpha = fade.value }) {
        if (tick < 0) return@Canvas
        // A camera looking into the grid from the front, turned a little and slowly swaying, like the classic.
        val yaw = 0.42f + 0.06f * kotlin.math.sin(clock.value * 0.05f)
        val pitch = 0.22f
        val cy = kotlin.math.cos(yaw); val sy = kotlin.math.sin(yaw)
        val cp = kotlin.math.cos(pitch); val sp = kotlin.math.sin(pitch)
        fun toCam(p: V3): V3 {
            val x1 = p.x * cy - p.z * sy
            val z1 = p.x * sy + p.z * cy
            val y2 = p.y * cp - z1 * sp
            val z2 = p.y * sp + z1 * cp
            return V3(x1, y2, z2 + n * 1.05f)
        }
        val focal = minOf(size.width, size.height) * 1.15f
        val mid = Offset(size.width / 2f, size.height / 2f)
        fun proj(c: V3) = Offset(mid.x + c.x / c.z * focal, mid.y + c.y / c.z * focal)
        val radius = 0.17f
        val light = V3(-0.5f, -0.7f, -0.5f).norm() // from the upper left, toward the viewer
        // Shade a surface direction: soft ambient + diffuse + a tight highlight.
        fun shade(base: Color, normal: V3): Color {
            val d = maxOf(0f, normal.dot(light))
            val h = maxOf(0f, normal.dot((light + V3(0f, 0f, -1f)).norm())).let { it * it * it * it * it * it * it * it * it * it * it * it }
            val lit = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(base, Color.Black, 0.78f), base, (0.18f + 0.95f * d).coerceIn(0f, 1f))
            return androidx.compose.ui.graphics.lerp(lit, Color.White, (h * 0.85f).coerceIn(0f, 1f))
        }
        // Everything drawn back to front.
        class Item(val depth: Float, val draw: () -> Unit)
        val items = ArrayList<Item>()
        // Straight stretches drawn as one long tube: joints only where a pipe starts, turns or ends.
        class Run(val a: V3, var b: V3, val color: Color, val pipe: Int, val dir: Int, var end: Boolean)
        val runs = ArrayList<Run>()
        segs.forEachIndexed { i, sg ->
            val b = if (i == segs.lastIndex) sg.a + (sg.b - sg.a) * grow.value else sg.b
            val prev = runs.lastOrNull()
            if (prev != null && !sg.ballAtA && prev.pipe == sg.pipe && prev.dir == sg.dir) prev.b = b
            else runs += Run(sg.a, b, sg.color, sg.pipe, sg.dir, false)
        }
        // A pipe's last run ends in a ball (the growing tip, or where it stopped).
        runs.forEachIndexed { i, r -> r.end = i == runs.lastIndex || runs[i + 1].pipe != r.pipe }
        runs.forEach { s ->
            val ca = toCam(s.a); val cb = toCam(s.b)
            if (ca.z < 0.5f || cb.z < 0.5f) return@forEach
            items += Item((ca.z + cb.z) / 2f) {
                val pa = proj(ca); val pb = proj(cb)
                val axis = Offset(pb.x - pa.x, pb.y - pa.y)
                val alen = kotlin.math.hypot(axis.x, axis.y)
                // Screen-space across direction, and the tube's half-width at each end (perspective).
                val across = if (alen > 0.01f) Offset(-axis.y / alen, axis.x / alen) else Offset(1f, 0f)
                val ra = radius / ca.z * focal; val rb = radius / cb.z * focal
                val tube = androidx.compose.ui.graphics.Path().apply {
                    moveTo(pa.x + across.x * ra, pa.y + across.y * ra)
                    lineTo(pb.x + across.x * rb, pb.y + across.y * rb)
                    lineTo(pb.x - across.x * rb, pb.y - across.y * rb)
                    lineTo(pa.x - across.x * ra, pa.y - across.y * ra)
                    close()
                }
                // The tube's surface normals across its width, in camera space: shaded bands make it round.
                val dir3 = (cb - ca).norm()
                val side = dir3.cross(V3(0f, 0f, 1f)).norm().let { if (it.len() < 0.1f) V3(1f, 0f, 0f) else it }
                val facing = side.cross(dir3).norm().let { if (it.z > 0f) it * -1f else it }
                // Which side of the tube the screen-space "across" points to.
                val sideSign = if (side.x * across.x + side.y * across.y >= 0f) 1f else -1f
                val stops = (0..8).map { k ->
                    val a = -1f + k / 4f // -1..1 across the tube
                    val ang = a * 1.5708f
                    val normal = (side * (kotlin.math.sin(ang) * sideSign) + facing * kotlin.math.cos(ang)).norm()
                    (k / 8f) to shade(s.color, normal)
                }
                val r = (ra + rb) / 2f
                val c = Offset((pa.x + pb.x) / 2f, (pa.y + pb.y) / 2f)
                drawPath(
                    tube,
                    Brush.linearGradient(*stops.toTypedArray(), start = Offset(c.x - across.x * r, c.y - across.y * r), end = Offset(c.x + across.x * r, c.y + across.y * r)),
                )
            }
            // A ball at each bend (and at the start of every pipe), like the classic.
            // A ball where the pipe starts or turns (every run begins at one), and at the pipe's end.
            items += Item(ca.z - 0.01f) { drawBall(proj(ca), radius * 1.32f / ca.z * focal, s.color, ::shade) }
            if (s.end) items += Item(cb.z - 0.01f) { drawBall(proj(cb), radius * 1.32f / cb.z * focal, s.color, ::shade) }
        }
        items.sortByDescending { it.depth }
        items.forEach { it.draw() }
    }
}

/** A lit sphere: brighter toward the light (upper left), with a small highlight. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBall(c: Offset, r: Float, color: Color, shade: (Color, V3) -> Color) {
    if (r <= 0.5f) return
    val bright = shade(color, V3(-0.45f, -0.6f, -0.66f).norm())
    val mid = shade(color, V3(0f, 0f, -1f))
    val dark = shade(color, V3(0.6f, 0.6f, -0.2f).norm())
    drawCircle(Brush.radialGradient(0f to bright, 0.45f to mid, 1f to dark, center = Offset(c.x - r * 0.35f, c.y - r * 0.4f), radius = r * 1.5f), r, c)
}

/** Starfield: a deep purple sky, darkest at the top and bottom, with stars drifting very slowly toward you. */
@Composable
private fun StarfieldSaver() {
    val count = if (Potato.on) 70 else 140
    val stars = remember { Array(count) { floatArrayOf(kotlin.random.Random.nextFloat() * 2 - 1, kotlin.random.Random.nextFloat() * 2 - 1, kotlin.random.Random.nextFloat()) } }
    val clock = rememberClock()
    val last = remember { floatArrayOf(0f) }
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF050210), Color(0xFF150828), Color(0xFF1E0A38), Color(0xFF150828), Color(0xFF050210)))),
    ) {
        val t = clock.value
        val dt = (t - last[0]).coerceIn(0f, 0.1f); last[0] = t
        val cx = size.width / 2f; val cy = size.height / 2f
        val spread = maxOf(size.width, size.height) * 0.6f
        stars.forEach { s ->
            s[2] -= dt * 0.035f
            if (s[2] <= 0.02f) { s[0] = kotlin.random.Random.nextFloat() * 2 - 1; s[1] = kotlin.random.Random.nextFloat() * 2 - 1; s[2] = 1f }
            val k = 1f / s[2]
            val p = Offset(cx + s[0] * spread * k * 0.25f, cy + s[1] * spread * k * 0.25f)
            if (p.x < -10 || p.y < -10 || p.x > size.width + 10 || p.y > size.height + 10) { s[2] = 1f; return@forEach }
            val near = (1f - s[2]).coerceIn(0f, 1f)
            drawCircle(Color(0xFFEDE4FF).copy(alpha = 0.25f + 0.75f * near), radius = 0.6f + 2.4f * near * near, center = p)
        }
    }
}
