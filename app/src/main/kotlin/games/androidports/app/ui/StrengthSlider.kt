package games.androidports.app.ui

import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import games.androidports.app.VibrationTarget

private const val STOPS = 4 // 0, 25, 50, 75, 100%

/** Pink-to-purple fill that gets deeper as the strength goes up. */
private val StrengthFill = Brush.horizontalGradient(listOf(Color(0xFF6E8BFF), Color(0xFFA64DF0), Color(0xFFFF4FB0)))

/**
 * Vibration strength: a gradient-filled track that snaps to 0/25/50/75/100%. Each new stop plays a sample at that
 * strength so it can be felt while dragging. Works with D-pad left/right, and dragging it never counts as a page swipe.
 * A Test button next to it plays the current strength again.
 */
@Composable
fun VibrationStrengthSlider(value: Float, target: VibrationTarget, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val ap = LocalAp.current
    val haptics = LocalHaptics.current
    val density = LocalDensity.current
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val tgt by rememberUpdatedState(target)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val pos by animateFloatAsState(value.coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 700f), label = "strength")

    fun set(v: Float) {
        val snapped = (Math.round(v.coerceIn(0f, 1f) * STOPS).toFloat() / STOPS)
        if (kotlin.math.abs(snapped - current) > 0.01f) {
            change(snapped)
            haptics?.sample(snapped, tgt, Haptic.Select)
        }
    }
    fun at(x: Float) = set(x / widthPx)
    // With a controller the slider is "picked up" with A before left/right move it, and put down again with A or B,
    // so moving the highlight past it never changes the strength by accident.
    var engaged by remember { androidx.compose.runtime.mutableStateOf(false) }
    // While picked up, the app's Back handling (B) just puts it down, like closing a keyboard.
    val putDown = remember { { engaged = false } }
    androidx.compose.runtime.DisposableEffect(engaged) {
        if (engaged) TextEditing.exit = putDown
        onDispose { if (TextEditing.exit === putDown) TextEditing.exit = null }
    }
    val knobGrow by animateFloatAsState(if (engaged) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "engaged")

    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val shape = RoundedCornerShape(50)
        Box(
            Modifier.weight(1f).height(36.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .blocksPageSwipes()
                .onFocusChanged { if (!it.isFocused) engaged = false }
                .padFocus(shape)
                .onPreviewKeyEvent { e ->
                    val select = e.key == Key.ButtonA || e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    val back = e.key == Key.ButtonB || e.key == Key.Back || e.key == Key.Escape
                    when {
                        select -> {
                            if (e.type == KeyEventType.KeyDown) { engaged = !engaged; haptics?.perform(Haptic.Tick) }
                            true
                        }
                        back && engaged -> { if (e.type == KeyEventType.KeyDown) engaged = false; true }
                        e.type != KeyEventType.KeyDown -> false
                        engaged && e.key == Key.DirectionLeft -> { set(current - 1f / STOPS); true }
                        engaged && e.key == Key.DirectionRight -> { set(current + 1f / STOPS); true }
                        // Not picked up: up/down/left/right move the highlight as usual.
                        else -> false
                    }
                }
                .focusable()
                .pointerInput(Unit) { detectTapGestures { o -> at(o.x) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> ch.consume(); at(ch.position.x) } },
        ) {
            val trackH = 12.dp
            val knob = 24.dp
            // Track, with the stops marked, and the gradient fill up to the knob.
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth().height(trackH).clip(shape).background(ap.outline.copy(alpha = 0.5f))
                    .drawBehind {
                        val w = size.width
                        val fillW = (pos * w).coerceAtLeast(size.height)
                        drawRoundRect(StrengthFill, Offset.Zero, Size(fillW, size.height), CornerRadius(size.height / 2))
                        for (i in 1 until STOPS) {
                            val x = w * i / STOPS
                            drawCircle(Color.White.copy(alpha = if (x <= fillW) 0.55f else 0.25f), radius = 2.dp.toPx(), center = Offset(x, size.height / 2))
                        }
                    },
            )
            // Knob.
            Box(
                Modifier.align(Alignment.CenterStart)
                    .offset {
                        val k = with(density) { knob.toPx() }
                        IntOffset((pos * (widthPx - k)).toInt(), 0)
                    }
                    .size(knob)
                    .graphicsLayer { val s = 1f + 0.08f * pos + 0.22f * knobGrow; scaleX = s; scaleY = s }
                    .shadow(6.dp, shape)
                    .clip(shape)
                    .background(Color.White)
                    .border(5.dp, StrengthFill, shape)
                    .padding(2.dp),
            )
        }
        // Test: feel the current strength again.
        Text(
            "Test", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.clip(shape).background(ButtonBrush).padFocus(shape)
                .clickable { haptics?.sample(current, tgt) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    // Tells the player how strength is made on this motor (helps when it seems not to change).

    }
}
