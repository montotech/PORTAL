package games.androidports.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import games.androidports.app.LocalPadMap
import games.androidports.app.PadAction
import games.androidports.app.PadInput
import games.androidports.app.PortUpdates
import games.androidports.core.Catalog
import games.androidports.core.Game
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.floor
import androidx.compose.ui.zIndex
import kotlin.math.pow

/*
 * The three Xbox 360-style Library views: Depth Stream (the 2008 dashboard: covers receding into the distance), Blades
 * (the 2005 blades: thin slices, the chosen one opens wide) and Channel Row (fan art behind a big title, a row of tiles
 * along the bottom). They share one way of moving: D-pad / left stick left and right step a game, spinning the right
 * stick races through, A opens the game, down goes to its buttons (up comes back), and a finger can drag or tap.
 */

// ------------------------------------------------------------------ Shared movement

@Stable
internal class FlowNav(start: Int) {
    var index by mutableIntStateOf(start)
    var count = 0
    /** The view itself (not one of its buttons) has the controller selector. */
    var focused by mutableStateOf(false)
    val focus = FocusRequester()
    val buttons = FocusRequester()
    fun step(d: Int): Boolean {
        val t = (index + d).coerceIn(0, (count - 1).coerceAtLeast(0))
        if (t == index) return false
        index = t
        return true
    }
}

@Composable
private fun rememberFlowNav(games: List<Game>): FlowNav {
    val padNow = LocalGamepadConnected.current
    val topClear = with(LocalDensity.current) { 110.dp.toPx() }
    val nav = remember { FlowNav(LibraryFocus.startFor(games, padNow, topClear).also { LibraryFocus.tops.clear() }) }
    nav.count = games.size
    // The game to come back to (the one you were on before opening a game's page or another tab), and the place this
    // view put itself: until you move, it keeps going back to that game, even if the list fills in a moment late.
    val remembered = remember { LibraryFocus.last }
    val placedAt = remember { intArrayOf(nav.index) }
    // A shorter list (another Library tab): stay inside it.
    if (nav.index > games.lastIndex) { nav.index = games.lastIndex.coerceAtLeast(0); placedAt[0] = nav.index }
    LaunchedEffect(games) {
        if (nav.index != placedAt[0]) return@LaunchedEffect
        val i = games.indexOfFirst { it.id == remembered }
        if (i >= 0 && i != nav.index) { nav.index = i; placedAt[0] = i }
    }
    // The chosen game is where the other views pick up from, and X favourites it while the view has the selector.
    // Only once you've moved (or it's the game you were on): a tab without that game doesn't make the view forget it.
    LaunchedEffect(nav.focused, nav.index, games) {
        val g = games.getOrNull(nav.index)
        if (g != null && (nav.index != placedAt[0] || g.id == remembered || remembered == null)) LibraryFocus.last = g.id
        if (nav.focused) LibraryFocus.id = games.getOrNull(nav.index)?.id
        else if (games.any { it.id == LibraryFocus.id }) LibraryFocus.id = null
    }
    // Right stick: circle it to race through (a sixth of a turn per game), like the cover flow.
    val haptics = LocalHaptics.current
    val spin = remember {
        object {
            var last = Float.NaN
            var turned = 0f
            fun move(x: Float, y: Float): Boolean {
                val mag = kotlin.math.hypot(x, y)
                if (mag < 0.5f) { last = Float.NaN; turned = 0f; return mag > 0.15f }
                val a = kotlin.math.atan2(y, x)
                if (!last.isNaN()) {
                    var d = a - last
                    if (d > Math.PI) d -= (2 * Math.PI).toFloat()
                    if (d < -Math.PI) d += (2 * Math.PI).toFloat()
                    turned += d
                    val step = (Math.PI / 3).toFloat()
                    while (turned > step) { turned -= step; if (nav.step(1)) haptics?.perform(Haptic.Tick) }
                    while (turned < -step) { turned += step; if (nav.step(-1)) haptics?.perform(Haptic.Tick) }
                }
                last = a
                return true
            }
        }
    }
    DisposableEffect(nav.focused) {
        val h: (Float, Float) -> Boolean = { x, y -> spin.move(x, y) }
        if (nav.focused) PadInput.rightStick = h
        PageHints.coverFlow = nav.focused
        PadInput.horizontalBias = nav.focused
        onDispose { if (PadInput.rightStick === h) PadInput.rightStick = null; PageHints.coverFlow = false; PadInput.horizontalBias = false }
    }
    return nav
}

/** The scroll position (game index, fractional while moving): read it only in layout or drawing. */
@Composable
private fun FlowNav.position(): State<Float> =
    // No overshoot: a bounce past the game and back read as a wiggle as each game landed.
    animateFloatAsState(index.toFloat(), spring(dampingRatio = 1f, stiffness = 230f, visibilityThreshold = 0.001f), label = "flowPos")

/** The element that holds the selector for the view: steps with left / right, opens with A, drags with a finger. */
@Composable
private fun Modifier.flowContainer(nav: FlowNav, games: List<Game>, onOpenGame: (String) -> Unit, dragStep: Dp = 56.dp): Modifier {
    val confirm = LocalPadMap.current.button(PadAction.Confirm).key
    val haptics = LocalHaptics.current
    val stepPx = with(LocalDensity.current) { dragStep.toPx() }
    return this
        .blocksPageSwipes()
        .pointerInput(games.size) {
            var acc = 0f
            detectHorizontalDragGestures(onDragStart = { acc = 0f }) { change, dx ->
                change.consume()
                acc += dx
                while (acc <= -stepPx) { acc += stepPx; if (nav.step(1)) haptics?.perform(Haptic.Tick) }
                while (acc >= stepPx) { acc -= stepPx; if (nav.step(-1)) haptics?.perform(Haptic.Tick) }
            }
        }
        .focusRequester(nav.focus)
        // Down goes to the chosen game's buttons (they sit inside the view, so the D-pad's own search can't reach them).
        .focusProperties { down = nav.buttons }
        .onFocusChanged { nav.focused = it.isFocused }
        .onPreviewKeyEvent { e ->
            // Only while the view itself has the selector: on its buttons, left / right move between the buttons.
            if (!nav.focused) return@onPreviewKeyEvent false
            val down = e.type == KeyEventType.KeyDown
            when (e.key) {
                Key.DirectionLeft -> { if (down && nav.step(-1)) haptics?.perform(Haptic.Tick); true }
                Key.DirectionRight -> { if (down && nav.step(1)) haptics?.perform(Haptic.Tick); true }
                confirm, Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                    if (down && e.nativeKeyEvent.repeatCount == 0) games.getOrNull(nav.index)?.let { onOpenGame(it.id) }
                    true
                }
                else -> false
            }
        }
        .focusable()
}

/** The chosen game's buttons; up from them goes back to the view. */
@Composable
private fun FlowButtons(nav: FlowNav, g: Game, installed: Map<String, String>, onOpenGame: (String) -> Unit) {
    Box(
        Modifier.focusRequester(nav.buttons).onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) { runCatching { nav.focus.requestFocus() }; true } else false
        },
    ) {
        PlayDetails(installed[g.id], { onOpenGame(g.id) }, update = if (g.id in PortUpdates.available) g else null, game = g)
    }
}

/** Name, developer and status, fading in each time the chosen game changes. The name lights up while the view has the selector. */
@Composable
private fun FlowTitle(nav: FlowNav, g: Game, big: Boolean = false, summary: Boolean = false) {
    // (No fade between games: racing through them, the text just switches and stays at full strength.)
    // The title keeps its normal colour when the selector is on it (the selector itself shows where it is).
    val nameColor = LocalAp.current.text
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(g.name, fontWeight = FontWeight.Black, fontSize = if (big) 26.sp else 19.sp, lineHeight = if (big) 29.sp else 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = nameColor)
        g.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        statusLabel(g)?.let { (label, color) -> StatusPill(label, color, slot = "flow") }
        if (summary) g.summary?.let { s ->
            val plain = remember(s) { s.replace(Regex("""[*_#>`\[\]]"""), "").replace(Regex("""\(https?://[^)]*\)"""), "").replace(Regex("""\s+"""), " ").trim() }
            if (plain.isNotEmpty()) Text(plain, fontSize = 13.sp, color = LocalAp.current.text.copy(alpha = 0.82f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val RingBrush = Brush.linearGradient(listOf(Color(0xFFFF4FB0), Color(0xFFA64DF0), Color(0xFF6E8BFF)))

/** The controller selector drawn round an element, at [alpha] (read while drawing). */
private fun Modifier.flowRing(corner: Dp, alpha: () -> Float): Modifier = this.drawWithContent {
    drawContent()
    val a = alpha()
    if (a <= 0.01f) return@drawWithContent
    val pad = 4.dp.toPx()
    val tl = Offset(-pad, -pad)
    val sz = Size(size.width + pad * 2, size.height + pad * 2)
    val cr = CornerRadius((corner + 4.dp).toPx())
    fun stroke(b: Brush, al: Float, w: Dp) = drawRoundRect(b, tl, sz, cr, alpha = al, style = Stroke(w.toPx()))
    stroke(RingBrush, 0.21f * a, 9.dp)
    stroke(SolidColor(Color.Black), 0.5f * a, 5.5.dp)
    stroke(RingBrush, a, 3.dp)
    stroke(SolidColor(Color.White), 0.9f * a, 1.dp)
}

/**
 * Selector strength for game [k]: fades out quickly as soon as the view starts moving and fades back in (270 ms) once
 * the chosen game has settled in front. One fade per change: it follows a single "settled" flag, not the moving
 * position (which made it flicker on and off as the motion eased in).
 */
@Composable
private fun rememberRing(nav: FlowNav, k: Int, pos: State<Float>): State<Float> {
    val settled by remember(nav) { androidx.compose.runtime.derivedStateOf { abs(pos.value - nav.index) < 0.02f } }
    // Only the chosen game ever reads "settled": when every game read it, all of them were rebuilt at once on the
    // frame the move landed, a hitch that made the last part of each slide jump to the end.
    val on = k == nav.index && nav.focused && settled
    return animateFloatAsState(if (on) 1f else 0f, tween(if (on) 270 else 90), label = "flowRing")
}

/** Stacking order from the exact scroll position, set during layout (no recomposing while moving). */
private fun Modifier.flowZ(z: () -> Float): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    layout(p.width, p.height) { p.place(0, 0, zIndex = z()) }
}

/** Tapping a game: the chosen one opens, any other one becomes the chosen one. */
private fun Modifier.flowTap(nav: FlowNav, k: Int, g: Game, onOpenGame: (String) -> Unit): Modifier =
    // The view holds the selector, never the single covers (they fly past too fast to keep it).
    this.focusProperties { canFocus = false }.clickable(interactionSource = MutableInteractionSource(), indication = null) {
        if (k == nav.index) onOpenGame(g.id) else nav.index = k
    }

/** Background art: the original game's fan art, else its original screenshot (never the port's own screenshots). */
private fun fanArtOf(g: Game): String? = g.fanArt ?: g.screenshot ?: g.cover

/** Heights above the Library's views in landscape: the top bar, and the tabs row with the gap under it (slimmer in Ultrawide View). */
internal object LibraryChrome {
    val topBar: Dp get() = if (Ultrawide.on) 46.dp else 56.dp
    val tabsRow: Dp get() = if (Ultrawide.on) 30.dp else 38.dp
}

/** How tall the view is: in landscape it fills the room between the tabs row and the dock, like the cover flow. */
@Composable
private fun flowHeight(portraitShare: Float): Dp {
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    return if (landscape) {
        val dockBelow = LocalToolbarInTopBar.current
        (config.screenHeightDp.dp - LibraryChrome.topBar - LibraryChrome.tabsRow - (if (dockBelow) DockClearance - 16.dp else 12.dp)).coerceIn(220.dp, 460.dp)
    } else (config.screenWidthDp.dp * portraitShare).coerceIn(260.dp, 620.dp)
}

// ------------------------------------------------------------------ A. Depth Stream

/**
 * Depth Stream: the chosen game's cover stands large at the front and the rest of the library recedes up and to the
 * right, each one smaller and dimmer. Landscape: name and buttons in the space to the left. Portrait: under the stream.
 */
@Composable
internal fun DepthStreamView(games: List<Game>, catalog: Catalog, installed: Map<String, String>, onOpenGame: (String) -> Unit) {
    if (games.isEmpty()) return
    val nav = rememberFlowNav(games)
    val posState = nav.position()
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val cur = games[nav.index.coerceIn(games.indices)]
    val stage: @Composable (Modifier) -> Unit = { m ->
        BoxWithConstraints(m.clipToBounds().flowContainer(nav, games, onOpenGame)) {
            val density = LocalDensity.current
            val sh = maxHeight
            val coverH = sh * 0.8f
            val coverW = coverH * (3f / 4.1f)
            val frontX = if (landscape) 18.dp else maxWidth * 0.07f
            // Sits a little higher (in line with Cover Flow and Blades).
            val top = (sh - coverH) * 0.3f
            val cw = with(density) { coverW.toPx() }
            val fx = with(density) { frontX.toPx() }
            val rise = with(density) { sh.toPx() } * 0.035f
            // The covers near the chosen one: a couple that slid off to the left, and the stream behind it.
            val from = (nav.index - 2).coerceAtLeast(0)
            val to = (nav.index + 7).coerceAtMost(games.lastIndex)
            for (k in from..to) key(games[k].id) {
                val g = games[k]
                val ring = rememberRing(nav, k, posState)
                fun o() = k - posState.value
                Box(
                    Modifier.flowZ { 100f - abs(o()) * 10f }
                        .padding(top = top).size(coverW, coverH)
                        .graphicsLayer {
                            val o = o()
                            transformOrigin = TransformOrigin(0f, 1f)
                            translationX = fx + when {
                                o <= 0f -> o * cw * 1.1f
                                o <= 1f -> o * cw * 0.8f
                                else -> cw * 0.8f + (o - 1f) * cw * 0.47f
                            }
                            translationY = -o.coerceAtLeast(0f) * rise
                            val s = 0.82f.pow(o.coerceAtLeast(0f))
                            scaleX = s; scaleY = s
                            alpha = if (o < 0f) (1f + o * 1.4f).coerceIn(0f, 1f) else (1f - (o - 4.5f).coerceAtLeast(0f)).coerceIn(0f, 1f)
                        }
                        .flowRing(4.dp) { ring.value }
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x33000000))
                        .flowTap(nav, k, g, onOpenGame),
                ) {
                    CoverImage(g, catalog.imageUrl(g.cover), contentDescription = g.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    // Further back is darker, plus a glossy edge on every cover.
                    Box(Modifier.fillMaxSize().drawWithContent {
                        val d = (k - posState.value).coerceIn(0f, 6f) * 0.09f
                        if (d > 0.005f) drawRect(Color.Black.copy(alpha = d))
                        drawRect(Brush.linearGradient(0f to Color.White.copy(alpha = 0.16f), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.15f)))
                    })
                }
            }
        }
    }
    val info: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowTitle(nav, cur)
            FlowButtons(nav, cur, installed, onOpenGame)
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxWidth().height(flowHeight(1f)).padding(start = 20.dp), verticalAlignment = Alignment.Bottom) {
            info(Modifier.width((config.screenWidthDp * 0.3f).dp).padding(bottom = 18.dp))
            stage(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stage(Modifier.fillMaxWidth().height(flowHeight(0.82f)))
            info(Modifier.padding(horizontal = 20.dp))
        }
    }
}

// ------------------------------------------------------------------ B. Blades

/**
 * Blades, stacked: the chosen game stands open in the middle, wide, with its fan art, box art, name and buttons; the
 * games before and after it are slices either side, each a little narrower than the one nearer the middle, stacked
 * with no gaps (nearer ones on top, tucked a few pixels over the next one out, with a short shadow cast outward).
 *
 * Every blade is one picture from fully open to fully closed: the game's fan art (else its original screenshot), bright
 * when open and dimmed as a slice (slices carry no name: only the open game is named). Nothing is swapped as a game
 * opens or closes, so nothing jumps; the box art, name and buttons fade in as a game lands and out as it leaves. Every
 * edge comes from one position along the row that only moves one way, with a glide that never overshoots, so the
 * slices move in single smooth motions.
 */
@Composable
internal fun BladesView(games: List<Game>, catalog: Catalog, installed: Map<String, String>, onOpenGame: (String) -> Unit) {
    if (games.isEmpty()) return
    val nav = rememberFlowNav(games)
    val posState = animateFloatAsState(nav.index.toFloat(), spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = 0.001f), label = "bladesPos")
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val h = flowHeight(1.15f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(h).padding(horizontal = 16.dp)) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        // The open game, the first slice beside it, how much narrower each next slice is, and how far each slice
        // tucks under its nearer neighbour.
        val openPx = wPx * (if (landscape) 0.73f else 0.8f)
        val nPx = with(density) { (if (landscape) (h * 0.13f).coerceAtLeast(30.dp) else 22.dp).toPx() }
        val r = 0.8f
        val lnr = kotlin.math.ln(r)
        val overPx = with(density) { 6.dp.toPx() }
        val openW = with(density) { openPx.toDp() }
        val from = (nav.index - 7).coerceAtLeast(0)
        val to = (nav.index + 7).coerceAtMost(games.lastIndex)
        fun depth(k: Int) = k - posState.value
        // Where a point along the row sits from the middle: the middle unit is open-game wide, then each unit out is
        // r times the one before. It only ever grows, so every edge glides one way.
        fun along(v: Float): Float {
            val a = abs(v)
            val d = openPx * a.coerceAtMost(0.5f) + (if (a > 0.5f) nPx * (r.pow(a - 0.5f) - 1f) / lnr else 0f)
            return if (v < 0f) -d else d
        }
        // A blade's two edges, from the middle; slices reach a little under their nearer neighbour.
        fun edges(d: Float): Pair<Float, Float> {
            var l = along(d - 0.5f)
            var rt = along(d + 0.5f)
            val a = abs(d).coerceAtMost(1f)
            if (d < 0f) rt += overPx * a else if (d > 0f) l -= overPx * a
            return l to rt
        }
        fun visW(d: Float) = edges(d).let { (l, rt) -> rt - l }
        val cornerPx = with(density) { 6.dp.toPx() }
        // Where each blade was last placed (for taps): blade index, left and right edge, nearest first.
        val hits = remember { ArrayList<Triple<Int, Float, Float>>() }
        Layout(
            content = {
                for (k in from..to) key(games[k].id) {
                    val g = games[k]
                    val near = abs(k - nav.index) <= 1
                    val ring = rememberRing(nav, k, posState)
                    val bg = LocalAp.current.bgBottom
                    // Every blade is laid out once at the open game's size and never re-measured while moving: each
                    // frame only moves it and changes how much of it shows (a clip), which is cheap. Re-measuring
                    // every blade on every frame stalled frames, most visibly as the slow end of each slide jumped.
                    Box(
                        Modifier
                            .drawWithContent {
                                val d = depth(k)
                                val w = visW(d)
                                val open = (1f - abs(d)).coerceIn(0f, 1f)
                                // A very short shadow cast outward (away from the middle) onto the slice beneath; a
                                // little more on the open game, on both sides.
                                val len = (4f + 6f * open) * 1.dp.toPx()
                                if (d <= 0.5f) drawRect(
                                    Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f), startX = -len, endX = 0f),
                                    topLeft = Offset(-len, 4f), size = Size(len, size.height - 8f),
                                )
                                if (d >= -0.5f) drawRect(
                                    Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent, startX = w, endX = w + len),
                                    topLeft = Offset(w, 4f), size = Size(len, size.height - 8f),
                                )
                                drawContent()
                                // A hairline light edge, and the controller selector round the part that shows.
                                drawRoundRect(Color.White.copy(alpha = 0.18f), size = Size(w, size.height), cornerRadius = CornerRadius(cornerPx), style = Stroke(1.dp.toPx()))
                                val rg = ring.value
                                if (rg > 0.01f) {
                                    val pad = 4.dp.toPx()
                                    val cr = CornerRadius(cornerPx + pad)
                                    drawRoundRect(RingBrush, Offset(-pad, -pad), Size(w + pad * 2, size.height + pad * 2), cr, alpha = rg, style = Stroke(3.dp.toPx()))
                                    drawRoundRect(Color.White.copy(alpha = 0.9f * rg), Offset(-pad, -pad), Size(w + pad * 2, size.height + pad * 2), cr, style = Stroke(1.dp.toPx()))
                                }
                            }
                            .graphicsLayer {
                                shape = SliceShape(visW(depth(k)), cornerPx)
                                clip = true
                            }
                            .background(Color(0xFF15111F)),
                    ) {
                        // The one picture, at the open width. A slice shows the part of it nearest the middle.
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    val d = depth(k)
                                    val open = (1f - abs(d)).coerceIn(0f, 1f)
                                    translationX = if (d < 0f) (visW(d) - openPx) * (1f - open) else 0f
                                },
                        ) {
                            AsyncImage(model = catalog.imageUrl(fanArtOf(g)), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            // The dark wash behind the details, only on the open game.
                            Box(
                                Modifier.fillMaxSize().graphicsLayer { alpha = (1f - abs(depth(k))).coerceIn(0f, 1f) }
                                    .background(Brush.horizontalGradient(0f to bg.copy(alpha = 0.92f), 0.45f to bg.copy(alpha = 0.6f), 0.8f to Color.Transparent)),
                            )
                        }
                        // Dimmed as a slice, a touch more further out, with a dark fade at the bottom under the name.
                        Box(
                            Modifier.fillMaxSize().drawWithContent {
                                val a = abs(depth(k))
                                drawRect(Color.Black.copy(alpha = 0.45f * a.coerceAtMost(1f) + 0.06f * (a - 1f).coerceAtLeast(0f)))
                                drawRect(
                                    Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f), startY = size.height * 0.45f, endY = size.height),
                                    alpha = a.coerceAtMost(1f),
                                )
                            },
                        )
                        // Box art, name and buttons: fade in as the game lands and out as it leaves. The buttons keep
                        // their place the whole time (the game being left keeps a copy of its own, not selectable), so
                        // the cover and name never jump up or down.
                        if (near) Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    val t = ((1f - abs(depth(k))) / 0.35f).coerceIn(0f, 1f)
                                    alpha = t * t * (3f - 2f * t)
                                },
                        ) {
                            val coverH = if (landscape) h * 0.6f else h * 0.36f
                            val box: @Composable () -> Unit = {
                                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = g.name, contentScale = ContentScale.Crop,
                                    modifier = Modifier.height(coverH).width(coverH * (3f / 4.1f)).clip(RoundedCornerShape(4.dp)),
                                )
                            }
                            val details: @Composable () -> Unit = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    FlowTitle(nav, g)
                                    if (k == nav.index) FlowButtons(nav, g, installed, onOpenGame)
                                    else Box(Modifier.focusProperties { canFocus = false }) {
                                        PlayDetails(installed[g.id], { onOpenGame(g.id) }, update = if (g.id in PortUpdates.available) g else null, game = g)
                                    }
                                }
                            }
                            if (landscape) Row(Modifier.fillMaxSize().padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                                box(); Box(Modifier.weight(1f)) { details() }
                            } else Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom)) {
                                box(); details()
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize().clipToBounds()
                // Taps: the blade under the finger (the nearest one where slices overlap). The chosen game opens, any
                // other becomes the chosen one. The open game's own buttons take their taps first.
                .pointerInput(games) {
                    detectTapGestures { at ->
                        val hit = hits.firstOrNull { (_, l, rt) -> at.x >= l && at.x <= rt } ?: return@detectTapGestures
                        val k = hit.first
                        if (k == nav.index) games.getOrNull(k)?.let { onOpenGame(it.id) } else nav.index = k
                    }
                }
                .flowContainer(nav, games, onOpenGame),
        ) { measurables, c ->
            // Measured once, all at the open game's size (this part doesn't follow the motion).
            val full = openPx.toInt().coerceAtLeast(1)
            val placeables = measurables.map { it.measure(Constraints.fixed(full, c.maxHeight)) }
            val ks = (from..to).toList()
            layout(c.maxWidth, c.maxHeight) {
                // Only placing follows the motion: each blade's left edge, nearer the middle on top.
                val p = posState.value
                val mid = c.maxWidth / 2f
                hits.clear()
                placeables.forEachIndexed { i, pl ->
                    val d = ks[i] - p
                    val (l, rt) = edges(d)
                    if (rt - l >= 3f) {
                        pl.place(kotlin.math.round(mid + l).toInt(), 0, zIndex = -abs(d))
                        hits.add(Triple(ks[i], mid + l, mid + rt))
                    }
                }
                hits.sortBy { abs(it.first - p) }
            }
        }
    }
}

/** The part of a blade that shows: [width] wide from its left edge, with slightly rounded corners. */
private data class SliceShape(val width: Float, val corner: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) =
        androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(0f, 0f, width.coerceIn(0f, size.width), size.height, CornerRadius(corner)),
        )
}

// ------------------------------------------------------------------ C. Channel Row

/**
 * Channel Row: the chosen game's fan art fills the view behind its big name, a line about it and its buttons, with
 * the library as a row of tiles along the bottom. The chosen tile is lifted, bigger and outlined.
 */
@Composable
internal fun ChannelRowView(games: List<Game>, catalog: Catalog, installed: Map<String, String>, onOpenGame: (String) -> Unit) {
    if (games.isEmpty()) return
    val nav = rememberFlowNav(games)
    val posState = nav.position()
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val h = flowHeight(1.3f)
    val cur = games[nav.index.coerceIn(games.indices)]
    val bg = LocalAp.current.bgBottom
    BoxWithConstraints(Modifier.fillMaxWidth().height(h).clipToBounds().flowContainer(nav, games, onOpenGame, dragStep = 44.dp)) {
        // Fan art, darkened toward the text and the bottom, changing slowly as the chosen game changes. While racing
        // through the row it waits for the highlight to rest a moment, so it doesn't flicker through every game.
        // Each new picture is loaded first, then fades in on top of whatever is showing, which stays exactly as it is
        // underneath until it's covered. Changing again part-way just starts the next one fading in over the
        // half-faded one, so the background never drops back to nothing and starts over.
        val context = androidx.compose.ui.platform.LocalContext.current
        val layers = remember { androidx.compose.runtime.mutableStateListOf<ArtLayer>() }
        // The fades run on their own, outside the wait-and-load step below: changing game again only cancels that
        // step, never a fade that's already going (which used to stop part-way, then jump to the end).
        val fadeScope = androidx.compose.runtime.rememberCoroutineScope()
        androidx.compose.runtime.LaunchedEffect(cur.id) {
            if (layers.lastOrNull()?.id == cur.id) return@LaunchedEffect
            if (layers.isNotEmpty()) kotlinx.coroutines.delay(260)
            val url = catalog.imageUrl(fanArtOf(cur)) ?: return@LaunchedEffect
            val req = coil.request.ImageRequest.Builder(context).data(url).size(1280, 720).build()
            val pic = runCatching { coil.Coil.imageLoader(context).execute(req).drawable }.getOrNull() ?: return@LaunchedEffect
            val layer = ArtLayer(cur.id, pic, androidx.compose.animation.core.Animatable(if (layers.isEmpty()) 1f else 0f))
            layers.add(layer)
            fadeScope.launch {
                layer.alpha.animateTo(1f, tween(950, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                // Fully covering what's beneath it now: those can go (never one above it, still fading in).
                val at = layers.indexOf(layer)
                if (at > 0) repeat(at) { layers.removeAt(0) }
            }
        }
        // The 60% strength is applied once to all the pictures together, not to each: two see-through pictures stacked
        // look stronger than one, so removing the covered one at the end of a fade made the art jump brighter-darker.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
            for (layer in layers) key(layer) {
                AsyncImage(
                    model = layer.picture, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = layer.alpha.value },
                )
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg.copy(alpha = 0.85f), 0.55f to bg.copy(alpha = 0.35f), 1f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to bg.copy(alpha = 0.35f), 0.35f to Color.Transparent, 1f to bg)))
        val density = LocalDensity.current
        val bigH = h * (if (landscape) 0.32f else 0.28f)
        val bigW = bigH * (3f / 4.1f)
        val small = 0.74f
        val gap = 12.dp
        val startX = 20.dp
        // Name, a line about it and the buttons, top left.
        // Always drawn above the tiles (they can never cover the buttons); the line about the game only shows when
        // there's height for it.
        Column(
            Modifier.zIndex(300f).padding(start = startX, top = 14.dp, end = 20.dp).fillMaxWidth(if (landscape) 0.6f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowTitle(nav, cur, big = true, summary = h >= 380.dp)
            FlowButtons(nav, cur, installed, onOpenGame)
        }
        val bw = with(density) { bigW.toPx() }
        val unit = bw * small + with(density) { gap.toPx() }
        val sx = with(density) { startX.toPx() }
        val from = (nav.index - 2).coerceAtLeast(0)
        val to = (nav.index + 12).coerceAtMost(games.lastIndex)
        for (k in from..to) key(games[k].id) {
            val g = games[k]
            val ring = rememberRing(nav, k, posState)
            fun o() = k - posState.value
            Box(
                Modifier.flowZ { 100f - abs(o()) }
                    .align(Alignment.BottomStart).padding(bottom = 14.dp).size(bigW, bigH)
                    .graphicsLayer {
                        val o = o()
                        transformOrigin = TransformOrigin(0f, 1f)
                        translationX = sx + when {
                            o <= 0f -> o * unit
                            o <= 1f -> o * (bw + with(density) { gap.toPx() })
                            else -> bw + with(density) { gap.toPx() } + (o - 1f) * unit
                        }
                        val s = 1f - (1f - small) * abs(o).coerceAtMost(1f)
                        scaleX = s; scaleY = s
                        alpha = if (o < 0f) (1f + o * 1.3f).coerceIn(0f, 1f) else 1f
                    }
                    .flowRing(6.dp) { ring.value }
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x33000000))
                    .flowTap(nav, k, g, onOpenGame),
            ) {
                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = g.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // The tiles that aren't chosen are a little dimmer.
                Box(Modifier.fillMaxSize().drawWithContent {
                    val d = abs(k - posState.value).coerceAtMost(1f) * 0.25f
                    if (d > 0.005f) drawRect(Color.Black.copy(alpha = d))
                })
            }
        }
    }
}

/** One background picture in the Channel Row, with how far it has faded in. */
private class ArtLayer(
    val id: String,
    val picture: android.graphics.drawable.Drawable,
    val alpha: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
)

// ------------------------------------------------------------------ View switch icons

/** A big card in front and smaller ones receding up to the right. */
@Composable
internal fun DepthStreamIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 20.dp, height = 16.dp)) {
        val w = size.width; val h = size.height
        val r = CornerRadius(1.5f)
        drawRoundRect(tint.copy(alpha = 0.35f), Offset(w * 0.78f, h * 0.12f), Size(w * 0.22f, h * 0.5f), r)
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.55f, h * 0.08f), Size(w * 0.3f, h * 0.66f), r)
        drawRoundRect(tint, Offset(0f, 0f), Size(w * 0.52f, h), r)
    }
}

/** Thin slices with one wide one open. */
@Composable
internal fun BladesIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 20.dp, height = 16.dp)) {
        val w = size.width; val h = size.height
        val r = CornerRadius(1.5f)
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(0f, 0f), Size(w * 0.12f, h), r)
        drawRoundRect(tint, Offset(w * 0.18f, 0f), Size(w * 0.46f, h), r)
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.7f, 0f), Size(w * 0.12f, h), r)
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.88f, 0f), Size(w * 0.12f, h), r)
    }
}

/** A wide picture with a row of tiles along its bottom. */
@Composable
internal fun ChannelRowIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 20.dp, height = 16.dp)) {
        val w = size.width; val h = size.height
        val r = CornerRadius(1.5f)
        drawRoundRect(tint.copy(alpha = 0.45f), Offset(0f, 0f), Size(w, h * 0.5f), r)
        drawRoundRect(tint, Offset(0f, h * 0.58f), Size(w * 0.3f, h * 0.42f), r)
        drawRoundRect(tint.copy(alpha = 0.6f), Offset(w * 0.36f, h * 0.66f), Size(w * 0.22f, h * 0.34f), r)
        drawRoundRect(tint.copy(alpha = 0.6f), Offset(w * 0.64f, h * 0.66f), Size(w * 0.22f, h * 0.34f), r)
    }
}
