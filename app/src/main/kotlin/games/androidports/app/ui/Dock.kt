package games.androidports.app.ui

import kotlin.math.roundToInt

import androidx.compose.ui.focus.focusProperties

import androidx.compose.ui.layout.layout

import androidx.compose.ui.draw.clipToBounds

import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import games.androidports.app.PadAction
import games.androidports.app.PadMap
import androidx.compose.ui.unit.sp


/** The dock's fill for a tab: Home wears the app's own pink-to-purple; the others their colour into purple. */
internal fun MainTab.fillStart(): Color = if (this == MainTab.Home) Color(0xFFE040A8) else accent
internal fun MainTab.fillEnd(): Color = if (this == MainTab.Home) Color(0xFFA64DF0) else androidx.compose.ui.graphics.lerp(accent, SitePurple, 0.45f)

enum class MainTab(val title: String, val accent: Color) {
    // The Library (Play) comes first, furthest left in the dock.
    Library("Play", Color(0xFFFF6B4A)),
    Home("Home", SitePurple),
    Games("Games", SitePink),
    Devices("Devices", SiteGreen),
    Compat("Compatibility", SiteBlue),
    Report("Report", SiteAmber),
    User("User", SiteCyan),
}

/**
 * The dock's pages in the order the user arranged them (Settings > Navigate > Dock Order); the enum's order by default.
 * Everything that walks the pages in order (the dock, the shoulder buttons, page slides) goes by this.
 */
object DockOrder {
    var tabs by mutableStateOf(MainTab.entries.toList())

    /** Turns saved page names into a full order: unknown names dropped, any missing page added at the end. */
    fun from(names: List<String>): List<MainTab> {
        val picked = names.mapNotNull { n -> MainTab.entries.firstOrNull { it.name == n } }.distinct()
        return picked + MainTab.entries.filter { it !in picked }
    }
}

/** Where this page sits in the dock (its place in [DockOrder]). */
val MainTab.dockIndex: Int get() = DockOrder.tabs.indexOf(this).coerceAtLeast(0)

@Composable
internal fun TabIcon(tab: MainTab, tint: Color, size: Dp = 20.dp) {
    // The drawn icons (Play, Games, Report) get the tab's name as their label too, like the ones that are vector icons:
    // screen readers can then say which tab it is, and tests can find the tab by name.
    val named = Modifier.semantics { contentDescription = tab.title }
    when (tab) {
        // A one-time pink dot when a new version of PORTAL is out, until Home has been opened.
        MainTab.Home -> Box(Modifier.size(size)) {
            Icon(Icons.Filled.Home, contentDescription = tab.title, tint = tint, modifier = Modifier.size(size))
            if (games.androidports.app.AppUpdate.hasUnseen) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp).size(7.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFFE040A8)),
                )
            }
        }
        MainTab.Games -> Box(named) { AtomIcon(size, tint = SolidColor(tint)) }
        MainTab.Devices -> Icon(ApIcons.Controller, contentDescription = tab.title, tint = tint, modifier = Modifier.size(size))
        MainTab.Compat -> Icon(ApIcons.Speed, contentDescription = tab.title, tint = tint, modifier = Modifier.size(size))
        MainTab.Report -> Box(named) { ReportIcon(size, tint) }
        // A small green dot while there are port updates the player hasn't seen on the Library page yet.
        MainTab.Library -> Box(Modifier.size(size).then(named)) {
            BooksIcon(size, tint = SolidColor(tint))
            if (games.androidports.app.PortUpdates.hasUnseen) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp).size(7.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF22C55E)),
                )
            }
        }
        MainTab.User -> Icon(ApIcons.Person, contentDescription = tab.title, tint = tint, modifier = Modifier.size(size))
    }
}

/**
 * Tab bar for the top-left corner: a shoulder-button hint on each side (they follow the user's mapping and controller style),
 * the tab icons between, and the selected tab's name beside its icon when there's room. The highlight slides between tabs.
 * The dock fits itself into the width it's given: tabs tighten up, and the name is dropped, before anything else is squeezed.
 *
 * Every moving part (the fill, each tab's width, its name fading in, its icon growing and brightening) follows one
 * spring per tab, read only while laying out and drawing. So nothing lands at a different moment from anything else,
 * and switching quickly just turns the springs around mid-way instead of restarting animations.
 */
@Composable
fun TopDock(
    current: MainTab, onSelect: (MainTab) -> Unit, pad: PadMap, modifier: Modifier = Modifier,
    /** The dock in the top bar: the controller highlight can go up onto its tabs (A picks one). */
    padReachable: Boolean = false,
) {
    val ap = LocalAp.current
    val shape = RoundedCornerShape(50)
    val tabs = DockOrder.tabs
    val quiet = remember { MutableInteractionSource() }
    // With a controller the shoulder buttons change pages, so the dock shows their hints. The D-pad skips the dock at
    // the bottom of the screen; the one at the top can be reached (up from the page) and picked with A.
    val gamepad = LocalGamepadConnected.current
    BoxWithConstraints(modifier) {
        val n = tabs.size
        // The pill is inset by the same 3dp on every side, so the gap round the first and last tabs' fill matches the
        // gap above and below it. With a controller, the shoulder-button hints sit at the ends and keep a little more.
        val sidePad = if (gamepad) 8.dp else 3.dp
        val fixed = sidePad * 2 + (if (gamepad) 66.dp else 0.dp) + 24.dp + 20.dp * n
        val labelRoom = 64.dp
        val roomy = maxWidth >= fixed + 6.dp * (2 * n) + labelRoom
        val tabPad = ((maxWidth - fixed - (if (roomy) labelRoom else 0.dp)) / (2 * n)).coerceIn(2.dp, 7.dp)
        val sels = tabs.map { t -> animateFloatAsState(if (t == current) 1f else 0f, DockMotion, label = "dock${t.name}") }
        val c1 by animateColorAsState(current.fillStart(), spring(stiffness = 380f), label = "dockFill1")
        val c2 by animateColorAsState(current.fillEnd(), spring(stiffness = 380f), label = "dockFill2")
        val shadow = Color.Black.copy(alpha = if (ap.dark) 0.55f else 0.22f)
        Row(
            Modifier
                // Short, hard shadow: the same pill, solid, a few pixels lower. No blur, no spread.
                .drawBehind {
                    drawRoundRect(shadow, topLeft = androidx.compose.ui.geometry.Offset(0f, 3.dp.toPx()), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                }
                .clip(shape)
                .background(ap.dockBg)
                .border(1.dp, ap.outline, shape)
                .padding(horizontal = sidePad, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (gamepad) PadGlyph(pad.button(PadAction.PrevTab), pad.style, 22.dp, Modifier.focusProperties { canFocus = false }.clickable(interactionSource = quiet, indication = null) { onSelect(tabs[(current.dockIndex + tabs.size - 1) % tabs.size]) })
            DockTabs(sels, { Brush.linearGradient(listOf(c1, c2)) }) { i ->
                val tab = tabs[i]
                val sel = sels[i]
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        // The selector goes round the tab as it's shown (just the icon when it isn't the current tab),
                        // so it sits outside the width trimming below.
                        .focusProperties { canFocus = !gamepad || padReachable }
                        .onFocusChanged { focused = it.isFocused }
                        .focusBorder(focused, shape)
                        // The tap and the selector's target are the tab as shown too: inside the trimming below they
                        // were as wide as the full name, overlapping the next tabs, so the D-pad skipped over some.
                        .clip(shape)
                        .clickable(interactionSource = quiet, indication = null) { onSelect(tab) }
                        // Width: icon only, plus a share of the name's width that follows this tab's spring.
                        .clipToBounds()
                        .layout { m, _ ->
                            val p = m.measure(androidx.compose.ui.unit.Constraints())
                            val closed = (tabPad * 2 + 20.dp).roundToPx()
                            val f = if (roomy) sel.value else 0f
                            val w = (closed + (p.width - closed) * f).roundToInt().coerceAtLeast(closed)
                            layout(w, p.height) { p.place(0, 0) }
                        }
                        .padding(horizontal = tabPad, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Two copies of the icon, grey and white, cross-fading: brightening without recomposing each frame.
                    Box(
                        Modifier.size(20.dp).graphicsLayer { val k = 0.85f + 0.15f * sel.value; scaleX = k; scaleY = k },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.graphicsLayer { alpha = 1f - sel.value }) { TabIcon(tab, ap.muted, 20.dp) }
                        Box(Modifier.graphicsLayer { alpha = sel.value }) { TabIcon(tab, Color.White, 20.dp) }
                    }
                    if (roomy) {
                        Text(
                            tab.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, softWrap = false,
                            modifier = Modifier.padding(start = 5.dp).graphicsLayer { alpha = sel.value },
                        )
                    }
                }
            }
            if (gamepad) PadGlyph(pad.button(PadAction.NextTab), pad.style, 22.dp, Modifier.focusProperties { canFocus = false }.clickable(interactionSource = quiet, indication = null) { onSelect(tabs[(current.dockIndex + 1) % tabs.size]) })
        }
    }
}

/** One spring for every part of the top dock (see [TopDock]). Critically-ish damped so it settles without a final hop. */
private val DockMotion = spring(dampingRatio = 0.9f, stiffness = 380f, visibilityThreshold = 0.0005f)

/**
 * The top dock's row of tabs with the gradient fill behind them. The fill's position and size are a blend of the tabs,
 * weighted by how selected each one is right now (from [sels]); tab positions come from this frame's layout. So the
 * fill is always glued to the tabs, however fast the selection changes.
 */
@Composable
private fun DockTabs(sels: List<androidx.compose.runtime.State<Float>>, fill: () -> Brush, tab: @Composable (Int) -> Unit) {
    val count = sels.size
    val rects = remember(count) { FloatArray(count * 4) }
    val placed = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.ui.layout.Layout(
        content = { for (i in 0 until count) tab(i) },
        modifier = Modifier.drawBehind {
            placed.intValue
            var sum = 0f; var x = 0f; var y = 0f; var w = 0f; var h = 0f
            for (i in 0 until count) {
                val s = sels[i].value.coerceAtLeast(0f)
                if (s <= 0f) continue
                sum += s; x += rects[i * 4] * s; y += rects[i * 4 + 1] * s; w += rects[i * 4 + 2] * s; h += rects[i * 4 + 3] * s
            }
            if (sum < 0.05f) return@drawBehind
            x /= sum; y /= sum; w /= sum; h /= sum
            drawRoundRect(fill(), topLeft = androidx.compose.ui.geometry.Offset(x, y), size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f), alpha = sum.coerceAtMost(1f))
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val ps = measurables.map { it.measure(loose) }
        val height = ps.maxOfOrNull { it.height } ?: 0
        val width = ps.sumOf { it.width }
        layout(width, height) {
            var x = 0
            ps.forEachIndexed { i, p ->
                val y = (height - p.height) / 2
                if (i < count) {
                    val o = i * 4
                    if (rects[o] != x.toFloat() || rects[o + 2] != p.width.toFloat() || rects[o + 3] != p.height.toFloat() || rects[o + 1] != y.toFloat()) {
                        rects[o] = x.toFloat(); rects[o + 1] = y.toFloat(); rects[o + 2] = p.width.toFloat(); rects[o + 3] = p.height.toFloat()
                        placed.intValue++
                    }
                }
                p.place(x, y)
                x += p.width
            }
        }
    }
}

/**
 * Phone held upright with no controller: the page icons sit in a bar at the bottom, in thumb reach, with the current
 * page's own tabs (when it has any) as a small row just above.
 */
@Composable
fun BottomNavBar(current: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    val ap = LocalAp.current
    val quiet = remember { MutableInteractionSource() }
    val shadow = Color.Black.copy(alpha = if (ap.dark) 0.55f else 0.22f)
    val tabs = DockOrder.tabs
    val c1 by animateColorAsState(current.fillStart(), label = "barFill1")
    val c2 by animateColorAsState(current.fillEnd(), label = "barFill2")
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(shadow, topLeft = androidx.compose.ui.geometry.Offset(0f, 3.dp.toPx()), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(30.dp.toPx()))
            }
            .clip(RoundedCornerShape(30.dp))
            .background(ap.dockBg)
            .border(1.dp, ap.outline, RoundedCornerShape(30.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The chosen page takes a bigger slot; the others squeeze closer together, so the bar keeps its length.
        val big = maxWidth * 0.22f
        val small = (maxWidth - big) / (tabs.size - 1)
        SlidingTabRow(tabs.size, current.dockIndex, Brush.linearGradient(listOf(c1, c2)), indicatorShape = RoundedCornerShape(50), spacing = 0.dp) { i ->
            val tab = tabs[i]
            val selected = tab == current
            val w by animateDpAsState(if (selected) big else small, spring(dampingRatio = 0.75f, stiffness = 420f), label = "barW")
            // The current page's icon is drawn about a third bigger again than before; scaled in place, so the bar keeps its size.
            val iconScale by animateFloatAsState(if (selected) 1.65f else 1f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "barIcon")
            val tint by animateColorAsState(if (selected) Color.White else ap.muted, label = "barTint")
            Column(
                Modifier.width(w).clip(RoundedCornerShape(50)).focusProperties { canFocus = false }
                    .clickable(interactionSource = quiet, indication = null) { onSelect(tab) }
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(26.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }, contentAlignment = Alignment.Center) {
                    TabIcon(tab, tint, 20.dp)
                }
            }
        }
    }
}

/**
 * Catches taps around the bottom bar that miss its icons (below it, over the system navigation area, at its ends) and
 * picks the page whose icon is in that column. Mirrors [BottomNavBar]'s layout: the chosen page takes 22% of the inner
 * width, the others share the rest. [sidePad] is the distance from this area's edge to the first icon.
 */
fun Modifier.dockTapCatcher(current: MainTab, onSelect: (MainTab) -> Unit, sidePad: androidx.compose.ui.unit.Dp): Modifier =
    this.pointerInput(current) {
        val tabs = DockOrder.tabs
        detectTapGestures { o ->
            val pad = sidePad.toPx()
            val inner = (size.width - pad * 2).coerceAtLeast(1f)
            val big = inner * 0.22f
            val small = (inner - big) / (tabs.size - 1)
            var x = pad
            var pick = tabs.last()
            for (t in tabs) {
                x += if (t == current) big else small
                if (o.x < x) { pick = t; break }
            }
            onSelect(pick)
        }
    }
