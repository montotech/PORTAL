package games.androidports.app.ui

import androidx.compose.ui.composed
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt


/**
 * A row of tabs with one fill behind the selected tab that slides (and stretches) to the new tab when the selection
 * changes, instead of blinking from one to the other. [selected] = -1 hides the fill.
 */
@Composable
fun SlidingTabRow(
    count: Int,
    selected: Int,
    indicator: Brush,
    modifier: Modifier = Modifier,
    indicatorShape: Shape = RoundedCornerShape(50),
    spacing: Dp = 2.dp,
    /** Spring damping for the fill: lower = more bounce. */
    damping: Float = 0.68f,
    /** Spring stiffness for the fill (higher = quicker). */
    stiffness: Float = 480f,
    /** Where each tab sits along the row (x, width in px), for scrolling the chosen one into view. */
    tabBounds: FloatArray? = null,
    /** Leave a small gap with a curved line before this tab (-1 for none). */
    dividerBefore: Int = -1,
    dividerColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Gray,
    tab: @Composable (index: Int) -> Unit,
) {
    // Where each tab was placed in the last layout pass. Written while placing and read while drawing the same frame,
    // so the fill never runs a frame behind tabs that are still moving (that lag made it "snap" into place at the end).
    val rects = remember(count) { FloatArray(count * 4) }
    // Bumped when a tab moves, so the fill redraws even when nothing else changed (tabs still easing after the slide).
    val moved = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var from by remember { mutableStateOf(selected) }
    var to by remember { mutableStateOf(selected) }
    val progress = remember { Animatable(1f) }

    // Where the fill was last drawn, and where the current move started from. A new tab picked mid-move starts from
    // wherever the fill is right now, so holding a trigger to race through the tabs glides instead of flickering back
    // and forth between tabs.
    val drawn = remember { FloatArray(4) }
    val start = remember { FloatArray(4) }
    var hasStart by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (selected == to) return@LaunchedEffect
        if (drawn[2] > 0f) { drawn.copyInto(start); hasStart = true } else hasStart = false
        from = to
        to = selected
        progress.snapTo(0f)
        progress.animateTo(1f, spring(dampingRatio = damping, stiffness = stiffness))
    }

    androidx.compose.ui.layout.Layout(
        content = { for (i in 0 until count) Box { tab(i) } },
        modifier = modifier.drawBehind {
            moved.intValue
            if (selected < 0 || to !in 0 until count) return@drawBehind
            val f = if (from in 0 until count) from else to
            val p = progress.value
            fun lerp(i: Int): Float {
                val a = if (hasStart) start[i] else rects[f * 4 + i]
                return a + (rects[to * 4 + i] - a) * p
            }
            val w = lerp(2).coerceAtLeast(0f)
            val h = lerp(3).coerceAtLeast(0f)
            if (w <= 0f || h <= 0f) return@drawBehind
            val outline = indicatorShape.createOutline(androidx.compose.ui.geometry.Size(w, h), layoutDirection, this)
            val x0 = lerp(0); val y0 = lerp(1)
            drawn[0] = x0; drawn[1] = y0; drawn[2] = w; drawn[3] = h
            // The gradient spans the fill itself, not the whole row: before, a tab at the left end only ever showed
            // the first colour (All Games looked plain pink instead of pink to purple).
            translate(x0, y0) {
                val full = drawContext.size
                drawContext.size = androidx.compose.ui.geometry.Size(w, h)
                drawOutline(outline, indicator)
                drawContext.size = full
            }
        }.drawBehind {
            // The divider: a gentle curve, like the edge of a card, in the gap before [dividerBefore].
            if (dividerBefore !in 1 until count) return@drawBehind
            val gapW = DividerGap.toPx()
            val x = rects[dividerBefore * 4] - gapW / 2f
            val h = size.height
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x + 1.5.dp.toPx(), h * 0.25f)
                quadraticBezierTo(x - 2.5.dp.toPx(), h * 0.5f, x + 1.5.dp.toPx(), h * 0.75f)
            }
            drawPath(path, dividerColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        },
    ) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val width = placeables.sumOf { it.width } + gap * (placeables.size - 1).coerceAtLeast(0) +
            (if (dividerBefore in 1 until placeables.size) DividerGap.roundToPx() else 0)
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var x = 0
            val dividerGap = DividerGap.roundToPx()
            placeables.forEachIndexed { i, pl ->
                if (i == dividerBefore && i > 0) x += dividerGap
                val y = (height - pl.height) / 2
                if (i < count) {
                    val o = i * 4
                    if (rects[o] != x.toFloat() || rects[o + 1] != y.toFloat() || rects[o + 2] != pl.width.toFloat() || rects[o + 3] != pl.height.toFloat()) {
                        rects[o] = x.toFloat(); rects[o + 1] = y.toFloat()
                        rects[o + 2] = pl.width.toFloat(); rects[o + 3] = pl.height.toFloat()
                        moved.intValue++
                    }
                    if (tabBounds != null && i * 2 + 1 < tabBounds.size) {
                        tabBounds[i * 2] = x.toFloat(); tabBounds[i * 2 + 1] = pl.width.toFloat()
                    }
                }
                pl.place(x, y)
                x += pl.width + gap
            }
        }
    }
}

/**
 * Lets a page with its own tabs (Games' rail, Compatibility's ratings) take one-finger swipes. The handler moves one tab in
 * [dir] (+1 = next, -1 = previous) and returns false when it's already at that end, so the swipe changes the main page instead.
 */
class SwipeTabs {
    var handler: ((dir: Int) -> Boolean)? = null
    /** The current page's own tabs, for the bottom navigation bar to show above the page icons. */
    var strip by androidx.compose.runtime.mutableStateOf<TabStrip?>(null)
    internal var stripOwner: Any? = null
}

/** A page's tabs as the bottom bar shows them. [visible] hides tabs that are folded away (e.g. the system tabs). */
class TabStrip(val labels: List<String>, val selected: Int, val onPick: (Int) -> Unit, val visible: (Int) -> Boolean = { true })

/** Publishes this page's tabs to the bottom navigation bar while the page is on screen. */
@Composable
fun RegisterTabStrip(strip: TabStrip) {
    val tabs = LocalSwipeTabs.current
    val owner = remember { Any() }
    androidx.compose.runtime.SideEffect { tabs.strip = strip; tabs.stripOwner = owner }
    androidx.compose.runtime.DisposableEffect(tabs) {
        onDispose { if (tabs.stripOwner === owner) { tabs.strip = null; tabs.stripOwner = null } }
    }
}

val LocalSwipeTabs = androidx.compose.runtime.staticCompositionLocalOf { SwipeTabs() }

/** Registers [onSwipe] for as long as the calling page is on screen. */
@Composable
fun SwipeTabsHandler(onSwipe: (dir: Int) -> Boolean) {
    val tabs = LocalSwipeTabs.current
    val latest = androidx.compose.runtime.rememberUpdatedState(onSwipe)
    androidx.compose.runtime.DisposableEffect(tabs) {
        val h: (Int) -> Boolean = { d -> latest.value(d) }
        tabs.handler = h
        onDispose { if (tabs.handler === h) tabs.handler = null }
    }
}

/**
 * Watches for a sideways swipe and reports its direction (+1 = swiped left, toward the next page) and how many fingers
 * were down. It only watches; it never takes the touch away.
 * A swipe counts unless something underneath actually scrolled sideways with it (a rail, the carousel, the cover flow);
 * vertical lists that nudged a little don't cancel it. Short, quick flicks count as well as long drags.
 */
fun Modifier.pageSwipes(enabled: Boolean, onSwipe: (dir: Int, fingers: Int) -> Unit): Modifier =
    if (!enabled) this else this.composed {
        val watcher = remember { SideScrollWatcher() }
        Modifier.nestedScroll(watcher).pointerInput(Unit) {
            val minDistance = 56.dp.toPx()
            val flickDistance = 28.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                watcher.sideways = 0f
                var fingers = 1
                var dx = 0f
                var dy = 0f
                val start = down.uptimeMillis
                var end = start
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Final)
                    fingers = maxOf(fingers, ev.changes.count { it.pressed })
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.first()
                    dx += c.position.x - c.previousPosition.x
                    dy += c.position.y - c.previousPosition.y
                    end = c.uptimeMillis
                    if (ev.changes.none { it.pressed }) break
                }
                val ms = (end - start).coerceAtLeast(1)
                val fast = ms < 260 && kotlin.math.abs(dx) > flickDistance
                val sidewaysEnough = kotlin.math.abs(dx) > 1.4f * kotlin.math.abs(dy)
                val scrolledSomething = kotlin.math.abs(watcher.sideways) > 4f
                val blocked = PageSwipeBlock.blocked && fingers == 1
                PageSwipeBlock.blocked = false
                if (!blocked && !scrolledSomething && sidewaysEnough && (kotlin.math.abs(dx) > minDistance || fast)) {
                    onSwipe(if (dx < 0) 1 else -1, fingers)
                }
            }
        }
    }

/** Set while a touch that started on a horizontal rail is in progress. */
object PageSwipeBlock {
    @Volatile var blocked = false
}

/** One-finger swipes that start on this element never change the page (two fingers still do). */
fun Modifier.blocksPageSwipes(): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        PageSwipeBlock.blocked = true
    }
}

/** Adds up how far anything underneath scrolled sideways during the current touch. */
private class SideScrollWatcher : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    var sideways = 0f
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
        sideways += consumed.x
        return androidx.compose.ui.geometry.Offset.Zero
    }
}

private val DividerGap = 12.dp
