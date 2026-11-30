package games.androidports.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

/**
 * A picture you can pinch to zoom (up to 4×) and drag around while zoomed; a double tap zooms in on that spot, or back
 * out. At normal size one-finger swipes are left alone, so a pager around it still swipes between pictures; while
 * zoomed, drags move the picture instead. [active] false (e.g. the pager moved to another picture) puts it back to
 * normal size. [onZoomed] reports whether it's zoomed in, so the pager can stop swiping meanwhile.
 */
@Composable
fun ZoomableBox(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    onZoomed: (Boolean) -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    val latestZoomed = androidx.compose.runtime.rememberUpdatedState(onZoomed)

    fun clamp(o: Offset, s: Float): Offset {
        val mx = (s - 1f) * size.width / 2f
        val my = (s - 1f) * size.height / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }
    fun set(s: Float, o: Offset) {
        val was = scale > 1.01f
        scale = s
        offset = clamp(o, s)
        val now = scale > 1.01f
        if (now != was) latestZoomed.value(now)
    }
    // Zooms to [target] keeping the point under [at] (in this box) where it is, smoothly.
    fun animateTo(target: Float, at: Offset) {
        scope.launch {
            val from = scale
            val fromOffset = offset
            val c = Offset(size.width / 2f, size.height / 2f)
            val endOffset = if (target <= 1f) Offset.Zero else (at - c) - (at - c - fromOffset) * (target / from)
            val t = Animatable(0f)
            t.animateTo(1f, tween(260)) {
                val k = value
                set(from + (target - from) * k, fromOffset + (endOffset - fromOffset) * k)
            }
        }
    }

    LaunchedEffect(active) { if (!active && scale != 1f) set(1f, Offset.Zero) }

    Box(
        modifier
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // Two fingers pinch; one finger only moves the picture once it's zoomed in.
                        if (fingers >= 2 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            val c = Offset(size.width / 2f, size.height / 2f)
                            // Keep the spot between the fingers under the fingers while zooming, then follow the drag.
                            val o = if (centroid != Offset.Unspecified) (centroid - c) - (centroid - c - offset) * (newScale / scale) else offset
                            set(newScale, o + pan)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { p -> if (scale > 1.01f) animateTo(1f, p) else animateTo(2.5f, p) })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}
