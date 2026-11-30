package games.androidports.app.ui

import games.androidports.app.Potato
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.graphics.drawscope.ContentDrawScope

/**
 * One selector for the whole screen when navigating with a controller or keyboard: a glowing outline that springs from
 * the previously focused item to the new one (and follows it while lists scroll). Items take part through
 * [focusBorder] / [padFocus]; anything shown in its own window (dialogs) wraps its content in [FocusRingHost] too.
 */
class FocusRingState {
    internal var host: LayoutCoordinates? = null
    internal var owner: Any? = null
    var target by mutableStateOf<Rect?>(null)
        internal set
    var shape by mutableStateOf<Shape>(CardShape)
        internal set
    /**
     * Where the selector may draw: the scroll area the focused item sits in (see [RingViewport]), so the selector never
     * draws over a header or footer outside it. Items outside any such area may draw anywhere.
     */
    var clip by mutableStateOf(Rect(-OPEN, -OPEN, OPEN, OPEN))
        internal set
    /** Goes up each time a different item takes focus, so the selector animates instead of jumping. */
    var moves by mutableIntStateOf(0)
        internal set
    /** Bumped by [cut]: the selector disappears at once instead of fading where the old item was. */
    var cuts by mutableIntStateOf(0)
        internal set
    /**
     * True while something full-screen sits over the page (a picture viewer): the selector fades away behind it and
     * comes back, on the same item, when it closes.
     */
    var hidden by mutableStateOf(false)
    /** Things that sit on top of the selector (the controller hint card): it's never drawn under them. */
    internal val occluders = HashMap<Any, LayoutCoordinates>()
    // The item that was focused when [cut] ran: ignored until it loses focus, so a page sliding away can't bring it back.
    private var cutKey: Any? = null

    internal fun report(key: Any, c: LayoutCoordinates, s: Shape, viewport: RingViewportState?, insetTop: Float = 0f): Boolean {
        val h = host ?: return false
        if (!c.isAttached || !h.isAttached) return false
        if (key === cutKey) return true
        val r = runCatching { h.localBoundingBoxOf(c, clipBounds = false) }.getOrNull() ?: return false
        if (owner !== key) { owner = key; moves++ }
        shape = s
        // [insetTop]: the visible box starts lower than the element (an outlined text field leaves room above its
        // border for the floating label), so the selector hugs the box instead.
        target = if (insetTop > 0f) r.copy(top = (r.top + insetTop).coerceAtMost(r.bottom)) else r
        clip = viewport?.coords?.takeIf { it.isAttached }
            ?.let { v -> runCatching { h.localBoundingBoxOf(v, clipBounds = false) }.getOrNull() }
            ?: Rect(-OPEN, -OPEN, OPEN, OPEN)
        return true
    }

    internal fun clear(key: Any) {
        if (cutKey === key) cutKey = null
        if (owner === key) { owner = null; target = null }
    }

    /** Hide the selector straight away (the page is changing); it comes back on the next item that takes focus. */
    fun cut() {
        cutKey = owner
        owner = null
        target = null
        cuts++
    }
}

private const val OPEN = 1_000_000f

val LocalFocusRing = staticCompositionLocalOf<FocusRingState?> { null }

/** Hides the page's selector while this is shown (call it from something opened over the page, before its window). */
@Composable
fun HidePageSelector() {
    val ring = LocalFocusRing.current ?: return
    androidx.compose.runtime.DisposableEffect(ring) {
        ring.hidden = true
        onDispose { ring.hidden = false }
    }
}

/** A scroll area the selector stays inside of (see [RingViewport]). */
class RingViewportState {
    internal var coords: LayoutCoordinates? = null
}

val LocalRingViewport = staticCompositionLocalOf<RingViewportState?> { null }

/**
 * Wrap a scrolling area in this so the selector around anything inside it is cut off at the area's edges, instead of
 * drawing over the header or buttons around it.
 */
@Composable
fun RingViewport(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val vp = remember { RingViewportState() }
    Box(modifier.onPlaced { vp.coords = it }) {
        CompositionLocalProvider(LocalRingViewport provides vp) { content() }
    }
}

@Composable
fun FocusRingHost(modifier: Modifier = Modifier, state: FocusRingState? = null, content: @Composable BoxScope.() -> Unit) {
    val ring = state ?: remember { FocusRingState() }
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val target = ring.target
    val anim = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    var shown by remember { mutableStateOf(false) }
    var lastMove by remember { mutableIntStateOf(-1) }
    val lastTarget = remember { arrayOfNulls<Rect>(1) }
    LaunchedEffect(target, ring.moves) {
        val t = target ?: return@LaunchedEffect
        val prev = lastTarget[0]
        lastTarget[0] = t
        if (!shown || anim.value == Rect.Zero) { anim.snapTo(t); shown = true; lastMove = ring.moves; return@LaunchedEffect }
        val spec = spring(dampingRatio = 0.78f, stiffness = 1090f, visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f))
        if (ring.moves != lastMove) {
            lastMove = ring.moves
            // Snappy: quick, with a slight overshoot (about half what it had).
            anim.animateTo(t, spec)
        } else if (anim.isRunning && prev != null) {
            // Same item, but it moved (its row is scrolling, tabs sliding to centre): carry the outline along with it
            // and keep its speed, so it stays level with things that move with the item instead of trailing behind.
            val v = anim.velocity
            anim.snapTo(anim.value.translate(t.left - prev.left, t.top - prev.top))
            anim.animateTo(t, spec, initialVelocity = v)
        } else anim.snapTo(t)
    }
    val alpha = remember { Animatable(0f) }
    val visible = keyboard && target != null && !ring.hidden
    var seenCuts by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible, ring.cuts) {
        val wasCut = ring.cuts != seenCuts
        seenCuts = ring.cuts
        if (wasCut && !visible) {
            // Cut: gone this frame. Next time it appears, it starts where the new item is.
            alpha.snapTo(0f); shown = false
        } else alpha.animateTo(if (visible) 1f else 0f, tween(140))
    }
    val glow = remember { Brush.linearGradient(listOf(Color(0xFFFF4FB0), Color(0xFFA64DF0), Color(0xFF6E8BFF))) }
    Box(
        modifier
            .onGloballyPositioned { ring.host = it }
            .drawWithContent {
                drawContent()
                val a = alpha.value
                if (a <= 0.01f) return@drawWithContent
                val r = anim.value
                if (r.width <= 0f || r.height <= 0f) return@drawWithContent
                val pad = 4.dp.toPx()
                val size = Size(r.width + pad * 2, r.height + pad * 2)
                val outline = ring.shape.createOutline(size, layoutDirection, this)
                val c = ring.clip
                // Cut out anything that sits above the selector, like the controller hint card.
                val host = ring.host
                val cover = androidx.compose.ui.graphics.Path()
                if (host != null && host.isAttached) ring.occluders.values.forEach { oc ->
                    if (oc.isAttached) runCatching { host.localBoundingBoxOf(oc, clipBounds = false) }.getOrNull()?.let { b ->
                        cover.addRoundRect(androidx.compose.ui.geometry.RoundRect(b, androidx.compose.ui.geometry.CornerRadius(b.height / 2f)))
                    }
                }
                clipRect(c.left, c.top, c.right, c.bottom) {
                    clipPath(cover, androidx.compose.ui.graphics.ClipOp.Difference) {
                        translate(r.left - pad, r.top - pad) {
                            // Glow, then a dark edge and a bright core, so the selector stands out even on the pink/lavender
                            // buttons and switches that share its colours.
                            // (Potato Mode: no soft glow or dark edge, just the line.)
                            if (!Potato.on) {
                                drawOutline(outline, glow, alpha = 0.21f * a, style = Stroke(9.dp.toPx()))
                                drawOutline(outline, Color.Black, alpha = 0.5f * a, style = Stroke(5.5.dp.toPx()))
                            }
                            drawOutline(outline, glow, alpha = a, style = Stroke(3.dp.toPx()))
                            drawOutline(outline, Color.White, alpha = 0.9f * a, style = Stroke(1.dp.toPx()))
                        }
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalFocusRing provides ring) { content() }
    }
}

/**
 * Everything the selector can land on in the main window, so that after scrolling with the right stick the next D-pad
 * press can start from what's on screen instead of jumping back to where the selector was.
 */
object FocusTargets {
    internal class Entry(val ring: FocusRingState, val request: () -> Unit) { var coords: LayoutCoordinates? = null; var focused = false }
    internal val entries = LinkedHashSet<Entry>()

    /** Where the selector last was (root coordinates): kept so it can come back there after a game or device page. */
    var lastSpot: Rect? = null

    /**
     * Focuses whatever can take the selector closest to [spot] (root coordinates), e.g. the same card it was on before a
     * game's page opened. Returns false when nothing qualifies.
     */
    fun focusNearest(ring: FocusRingState?, spot: Rect): Boolean {
        val c = spot.center
        val best = entries.asSequence()
            .filter { ring == null || it.ring === ring }
            .mapNotNull { e -> e.coords?.takeIf { it.isAttached }?.let { co -> runCatching { co.boundsInRoot() }.getOrNull()?.let { e to it } } }
            .filter { (_, b) -> b.width > 0f && b.height > 0f }
            .sortedBy { (_, b) -> (b.center - c).getDistance() + kotlin.math.abs(b.width - spot.width) * 0.25f }
            .take(4)
            .toList()
        for ((e, _) in best) {
            runCatching { e.request() }
            if (e.focused) return true
        }
        return false
    }

    /**
     * Focuses the first item (top to bottom, then left to right) that's on screen inside [area] (root coordinates).
     * Returns false when nothing qualifies.
     */
    fun focusFirstVisible(ring: FocusRingState?, area: Rect): Boolean {
        val best = entries.asSequence()
            .filter { ring == null || it.ring === ring }
            .mapNotNull { e -> e.coords?.takeIf { it.isAttached }?.let { c -> runCatching { c.boundsInRoot() }.getOrNull()?.let { e to it } } }
            // Mostly on screen: at least half its height inside the area.
            .filter { (_, b) -> b.width > 0f && b.height > 0f && b.left < area.right && b.right > area.left &&
                minOf(b.bottom, area.bottom) - maxOf(b.top, area.top) >= b.height * 0.5f }
            .sortedWith(compareBy<Pair<Entry, Rect>> { it.second.top.toInt() / 24 }.thenBy { it.second.left })
            .toList()
        // Some outlined things can't take focus (a disabled button, a label that only shows the outline style), and
        // asking them does nothing. Try each in order until one really is focused.
        for ((e, _) in best) {
            runCatching { e.request() }
            if (e.focused) return true
        }
        return false
    }
}

/**
 * Marks this element as the selector's target while [focused]. Without a [FocusRingHost] around it, draws a plain
 * outline instead. Put it before the element's `.clickable` / `.focusable`.
 */
fun Modifier.focusBorder(focused: Boolean, shape: Shape = CardShape): Modifier = this then FocusRingElement(shape, focused)

/** Tracks focus and shows the selector on this element: put it before `.clickable`. */
fun Modifier.padFocus(shape: Shape = CardShape, insetTop: androidx.compose.ui.unit.Dp = 0.dp): Modifier =
    this then FocusRingElement(shape, null, insetTop)

/**
 * The selector hook behind [focusBorder] and [padFocus], written as a modifier node rather than a `composed` modifier:
 * a card scrolling into view no longer runs a small composition of its own (remembers, effects, state) just to be
 * selectable. Cards that aren't focused do almost nothing; only the focused one follows its position every frame.
 *
 * [external] is the caller's own focus flag (focusBorder); null means "use this element's own focus" (padFocus).
 */
private class FocusRingElement(val shape: Shape, val external: Boolean?, val insetTop: androidx.compose.ui.unit.Dp = 0.dp) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(shape, external, insetTop)
    override fun update(node: FocusRingNode) = node.update(shape, external, insetTop)
    override fun equals(other: Any?) = other is FocusRingElement && other.shape == shape && other.external == external && other.insetTop == insetTop
    override fun hashCode() = (shape.hashCode() * 31 + (external?.hashCode() ?: 0)) * 31 + insetTop.hashCode()
}

private class FocusRingNode(var shape: Shape, var external: Boolean?, var insetTop: androidx.compose.ui.unit.Dp = 0.dp) : DelegatingNode(),
    CompositionLocalConsumerModifierNode, FocusEventModifierNode, FocusRequesterModifierNode,
    LayoutAwareModifierNode, DrawModifierNode {

    private var ring: FocusRingState? = null
    private var viewport: RingViewportState? = null
    private var entry: FocusTargets.Entry? = null
    private var coords: LayoutCoordinates? = null
    private var selfFocused = false
    /** No selector to report to (no host, or it can't see this element): draw a plain outline instead. */
    private var fallback = false
    /** Follows this element's position, only while it's the one with the selector. */
    private var follower: PositionFollower? = null

    private val shown get() = external ?: selfFocused

    override fun onAttach() {
        ring = currentValueOf(LocalFocusRing)
        viewport = currentValueOf(LocalRingViewport)
        ring?.let { r -> entry = FocusTargets.Entry(r) { requestFocus() }.also { FocusTargets.entries += it } }
        refresh()
    }

    override fun onDetach() {
        entry?.let { FocusTargets.entries -= it }
        entry = null
        ring?.clear(this)
        coords = null
        // The follower stays delegated: it's detached and re-attached along with this node (lists reuse cards), and
        // [refresh] drops it on the next re-attach if this card isn't the focused one any more.
    }

    fun update(shape: Shape, external: Boolean?, insetTop: androidx.compose.ui.unit.Dp = 0.dp) {
        val before = shown
        val shapeChanged = shape != this.shape || insetTop != this.insetTop
        this.shape = shape
        this.external = external
        this.insetTop = insetTop
        if (shown != before || (shown && shapeChanged)) refresh()
    }

    override fun onFocusEvent(focusState: FocusState) {
        entry?.focused = focusState.isFocused
        val before = shown
        selfFocused = focusState.isFocused
        if (shown != before) refresh()
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        coords = coordinates
        entry?.coords = coordinates
        if (shown) report()
    }

    /** Starts or stops following the position, and tells the selector to come here or let go. */
    private fun refresh() {
        if (!isAttached) return
        if (shown) {
            if (follower == null) follower = delegate(PositionFollower { c -> coords = c; report() })
            report()
        } else {
            follower?.let { undelegate(it) }
            follower = null
            ring?.clear(this)
            if (fallback) { fallback = false; invalidateDraw() }
        }
        if (ring == null) invalidateDraw()
    }

    private fun report() {
        val r = ring ?: return
        val c = coords?.takeIf { it.isAttached } ?: return
        if (selfFocused || external == true) runCatching { FocusTargets.lastSpot = c.boundsInRoot() }
        val inset = if (insetTop > 0.dp) with(currentValueOf(androidx.compose.ui.platform.LocalDensity)) { insetTop.toPx() } else 0f
        val missed = !r.report(this, c, shape, viewport, inset)
        if (missed != fallback) { fallback = missed; invalidateDraw() }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (shown && (ring == null || fallback)) {
            drawOutline(shape.createOutline(size, layoutDirection, this), Accent, style = Stroke(2.dp.toPx()))
        }
    }
}

/** Calls [onMoved] whenever the element it's on moves or resizes on screen (scrolling included). */
private class PositionFollower(val onMoved: (LayoutCoordinates) -> Unit) : Modifier.Node(), GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = onMoved(coordinates)
}

/** The selector is never drawn over this element (e.g. the controller hint card in the corner). */
fun Modifier.coversFocusRing(): Modifier = this.composed {
    val ring = LocalFocusRing.current ?: return@composed Modifier
    val key = remember { Any() }
    DisposableEffect(ring) { onDispose { ring.occluders.remove(key) } }
    Modifier.onPlaced { ring.occluders[key] = it }
}
