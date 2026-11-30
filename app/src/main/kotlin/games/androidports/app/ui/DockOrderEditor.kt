package games.androidports.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Settings > Navigate > Dock Order opens the editor (drawn over the whole app by AppRoot). */
object DockOrderEdit {
    var open by mutableStateOf(false)
}

/**
 * Rearranging the dock's pages. The screen dims and the dock's place (top or bottom, wherever the dock is) lights up
 * with the pages as large tiles, which can be:
 * - dragged with a finger,
 * - moved with a controller: pick a page with left/right, press A to lift it, then left/right moves it (A or B drops
 *   it); or move the highlighted page straight away with the bumpers (LB / RB).
 * Save keeps the new order, Reset puts back the default order (still to be saved), Cancel leaves it as it was.
 */
@Composable
fun DockOrderEditor(current: List<MainTab>, dockAtBottom: Boolean, onSave: (List<MainTab>) -> Unit, onClose: () -> Unit) {
    val ap = LocalAp.current
    var order by remember { mutableStateOf(current) }
    var sel by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    var rowFocused by remember { mutableStateOf(false) }
    // The page being dragged with a finger, and how far it has been pulled from its slot (px).
    var dragging by remember { mutableIntStateOf(-1) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    val rowFocus = remember { FocusRequester() }
    val pad = games.androidports.app.LocalPadMap.current
    val gamepad = LocalGamepadConnected.current

    fun move(from: Int, to: Int) {
        if (from !in order.indices || to !in order.indices || from == to) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
    }

    BackHandler { if (held) held = false else onClose() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { rowFocus.requestFocus() } }

    Box(
        Modifier.fillMaxSize().zIndex(500f).background(Color.Black.copy(alpha = 0.72f))
            // Taps on the dimmed part do nothing (they don't reach the page underneath).
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(
            Modifier.fillMaxWidth().align(if (dockAtBottom) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val hint = if (gamepad) "Left / right to pick a page, A to lift and move it (or LB / RB)" else "Drag the pages into the order you like"
            val title: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Dock Order", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    Text(hint, fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
                }
            }
            val buttons: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val pill = RoundedCornerShape(50)
                    Text(
                        "Cancel", fontWeight = FontWeight.SemiBold, color = Color.White,
                        modifier = Modifier.clip(pill).border(1.dp, Color.White.copy(alpha = 0.35f), pill).padFocus(pill)
                            .clickable { onClose() }.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                    Text(
                        "Reset to Default", fontWeight = FontWeight.SemiBold, color = Color.White,
                        modifier = Modifier.clip(pill).border(1.dp, Color.White.copy(alpha = 0.35f), pill).padFocus(pill)
                            .clickable { order = MainTab.entries.toList(); held = false }.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                    Text(
                        "Save", fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(pill).background(ButtonBrush).padFocus(pill)
                            .clickable { onSave(order) }.padding(horizontal = 26.dp, vertical = 10.dp),
                    )
                }
            }
            // The title and buttons sit on the screen side of the dock, so the dock area itself stays at the edge.
            if (dockAtBottom) { title(); buttons() }

            // The lit-up dock.
            BoxWithConstraints(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(ap.dockBg)
                    .border(2.dp, ButtonBrush, RoundedCornerShape(26.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val n = order.size
                val gap = 6.dp
                val tileW = ((maxWidth - gap * (n - 1)) / n).coerceAtMost(84.dp)
                val slotPx = with(LocalDensity.current) { (tileW + gap).toPx() }
                Row(
                    Modifier
                        .focusRequester(rowFocus)
                        .onFocusChanged { rowFocused = it.isFocused; if (!it.isFocused) held = false }
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft -> { if (held) { move(sel, sel - 1); sel = (sel - 1).coerceAtLeast(0) } else sel = (sel - 1).coerceAtLeast(0); true }
                                Key.DirectionRight -> { if (held) { move(sel, sel + 1); sel = (sel + 1).coerceAtMost(n - 1) } else sel = (sel + 1).coerceAtMost(n - 1); true }
                                // Bumpers: move the highlighted page one place, no need to lift it first.
                                Key.ButtonL1 -> { move(sel, sel - 1); sel = (sel - 1).coerceAtLeast(0); true }
                                Key.ButtonR1 -> { move(sel, sel + 1); sel = (sel + 1).coerceAtMost(n - 1); true }
                                Key.ButtonA, Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { held = !held; true }
                                Key.ButtonB -> if (held) { held = false; true } else false
                                else -> false
                            }
                        }
                        .focusable(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    order.forEachIndexed { i, tab ->
                        androidx.compose.runtime.key(tab) {
                            val picked = rowFocused && i == sel
                            val lifted = (picked && held) || dragging == i
                            val lift by animateFloatAsState(if (lifted) 1f else 0f, label = "dockLift")
                            val shape = RoundedCornerShape(18.dp)
                            Column(
                                Modifier
                                    .width(tileW)
                                    .zIndex(if (dragging == i) 2f else if (lifted) 1f else 0f)
                                    .offset { IntOffset(if (dragging == i) dragDx.roundToInt() else 0, (-6.dp.toPx() * lift).roundToInt()) }
                                    .graphicsLayer { val k = 1f + 0.08f * lift; scaleX = k; scaleY = k }
                                    .clip(shape)
                                    .background(ap.tagBg)
                                    .border(if (picked) 2.dp else 1.dp, if (picked) Color.White else ap.outline, shape)
                                    .pointerInput(tab) {
                                        detectDragGestures(
                                            onDragStart = { dragging = order.indexOf(tab); dragDx = 0f; sel = dragging },
                                            onDragEnd = { dragging = -1; dragDx = 0f },
                                            onDragCancel = { dragging = -1; dragDx = 0f },
                                        ) { change, amount ->
                                            change.consume()
                                            dragDx += amount.x
                                            // Past half a slot: swap with the neighbour and carry on from the new slot.
                                            while (dragDx > slotPx / 2 && dragging < order.lastIndex) { move(dragging, dragging + 1); dragging++; dragDx -= slotPx }
                                            while (dragDx < -slotPx / 2 && dragging > 0) { move(dragging, dragging - 1); dragging--; dragDx += slotPx }
                                            sel = dragging
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                // Each page's icon in its own gradient, as in the dock when it's the current page.
                                Box(
                                    Modifier.size(38.dp).clip(RoundedCornerShape(50))
                                        .background(Brush.linearGradient(listOf(tab.fillStart(), tab.fillEnd()))),
                                    contentAlignment = Alignment.Center,
                                ) { TabIcon(tab, Color.White, 22.dp) }
                                Text(
                                    if (tab == MainTab.Compat) "Compat" else tab.title,
                                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    color = ap.muted,
                                )
                            }
                        }
                    }
                }
            }
            if (!dockAtBottom) { title(); buttons() }
            if (gamepad) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PadGlyph(games.androidports.app.PadButton.L1, pad.style, 20.dp)
                PadGlyph(games.androidports.app.PadButton.R1, pad.style, 20.dp)
                Text("move the highlighted page · down for Save", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}
