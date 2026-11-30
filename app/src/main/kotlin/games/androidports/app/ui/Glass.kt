package games.androidports.app.ui

import games.androidports.app.Potato
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * "Snapshot glass": a frosted look that's the same on every phone and Android version (Android's own window blur only
 * exists on 12+, and phones and emulators can switch it off).
 *
 * When a popup opens, one picture of the app's screen is taken (PixelCopy), shrunk to a tenth of its size and softened
 * with a quick box blur. Popups then show that picture behind themselves: the quick menu inside its own panel, the
 * others full screen behind the popup (see [GlassBackdrop]). A faint grain on top gives it the "acrylic" feel.
 */
object Glass {
    /** The latest snapshot: tiny and blurred. [screenSize] is the size it stands for, [origin] where that sits on screen. */
    class Snapshot(val image: ImageBitmap, val screenSize: IntSize, val origin: Offset)

    /** Full-screen frosted backdrop behind popups (shown by [GlassBackdrop]); null when no popup wants one. */
    var backdrop by mutableStateOf<Snapshot?>(null)
        private set
    /** How dark the backdrop is (the popup's dim amount). */
    var backdropDim by mutableStateOf(0.45f)
        private set
    /** Whether the backdrop gets the acrylic grain (the screenshot viewer turns it off for a clean blur). */
    var backdropGrain by mutableStateOf(true)
    private var holders = 0

    /** Takes a frosted snapshot of [activity]'s screen (null if it can't, e.g. before the first frame). */
    suspend fun capture(activity: Activity): Snapshot? {
        // Potato Mode: no frosted snapshot (popups fall back to their plain tint).
        if (Potato.on) return null
        val window = activity.window ?: return null
        val view = window.decorView
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null
        val loc = IntArray(2).also { view.getLocationOnScreen(it) }
        val full = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val ok = suspendCancellableCoroutine { cont ->
            runCatching {
                PixelCopy.request(window, full, { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            }.onFailure { if (cont.isActive) cont.resume(false) }
        }
        if (!ok) { full.recycle(); return null }
        val small = withContext(Dispatchers.Default) {
            runCatching { shrinkAndBlur(full) }.getOrNull().also { full.recycle() }
        } ?: return null
        return Snapshot(small.asImageBitmap(), IntSize(w, h), Offset(loc[0].toFloat(), loc[1].toFloat()))
    }

    /** A popup opened: show the frosted backdrop behind it. */
    fun hold(s: Snapshot?, dim: Float) {
        holders++
        backdropDim = dim
        if (s != null) backdrop = s
    }

    /** That popup closed: the backdrop goes once no popup needs it. */
    fun release() {
        holders = (holders - 1).coerceAtLeast(0)
        if (holders == 0) backdrop = null
    }

    /** A tenth of the size (in two steps, so it stays smooth), then two passes of a small box blur. */
    private fun shrinkAndBlur(src: Bitmap): Bitmap {
        val tw = (src.width / 10).coerceAtLeast(24)
        val th = (src.height / 10).coerceAtLeast(24)
        val mid = Bitmap.createScaledBitmap(src, (src.width / 3).coerceAtLeast(tw), (src.height / 3).coerceAtLeast(th), true)
        val small = Bitmap.createScaledBitmap(mid, tw, th, true).copy(Bitmap.Config.ARGB_8888, true)
        if (mid !== src && mid !== small) mid.recycle()
        val px = IntArray(tw * th)
        small.getPixels(px, 0, tw, 0, 0, tw, th)
        repeat(2) { boxBlur(px, tw, th, 2) }
        small.setPixels(px, 0, tw, 0, 0, tw, th)
        return small
    }

    /** Separable box blur with [r] pixels each side (runs on a tiny bitmap, so it's quick). */
    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        fun pass(from: IntArray, to: IntArray, horizontal: Boolean) {
            val lines = if (horizontal) h else w
            val len = if (horizontal) w else h
            for (line in 0 until lines) {
                for (i in 0 until len) {
                    var a = 0; var rr = 0; var g = 0; var b = 0; var n = 0
                    for (d in -r..r) {
                        val j = (i + d).coerceIn(0, len - 1)
                        val c = if (horizontal) from[line * w + j] else from[j * w + line]
                        a += (c ushr 24) and 255; rr += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
                    }
                    val out = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
                    if (horizontal) to[line * w + i] = out else to[i * w + line] = out
                }
            }
        }
        pass(px, tmp, true)
        pass(tmp, px, false)
    }

    /** A small tile of very faint light and dark specks, repeated over glass for the acrylic grain. */
    val grain: ImageBitmap by lazy {
        val size = 96
        val rnd = java.util.Random(7)
        val px = IntArray(size * size) {
            val light = rnd.nextBoolean()
            val a = rnd.nextInt(22)
            if (light) (a shl 24) or 0xFFFFFF else (a shl 24)
        }
        Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    val grainBrush: ShaderBrush by lazy { ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)) }
}

/** The Activity behind a context (dialogs wrap it). */
internal tailrec fun Context.glassActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.glassActivity()
    else -> null
}

/** Draws the part of [snap] that lies behind this element (at [posOnScreen]), stretched back to screen size. */
internal fun DrawScope.drawSnapshot(snap: Glass.Snapshot, posOnScreen: Offset) {
    drawImage(
        snap.image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(snap.image.width, snap.image.height),
        dstOffset = IntOffset((snap.origin.x - posOnScreen.x).toInt(), (snap.origin.y - posOnScreen.y).toInt()),
        dstSize = snap.screenSize,
        filterQuality = FilterQuality.Low,
    )
}

/**
 * Snapshot glass for a panel: the frosted picture of what's behind it, a [tint] over that, then the grain. Put this
 * before any scale/alpha animation in the modifier chain (it measures where the panel sits at full size).
 */
fun Modifier.snapshotGlass(snap: () -> Glass.Snapshot?, tint: Color, content: Modifier = Modifier): Modifier {
    val pos = floatArrayOf(0f, 0f)
    return this.onGloballyPositioned { c -> val p = c.positionOnScreen(); pos[0] = p.x; pos[1] = p.y }
        .then(content)
        .drawBehind {
            snap()?.let { drawSnapshot(it, Offset(pos[0], pos[1])) }
            drawRect(tint)
            drawRect(Glass.grainBrush)
        }
}

/**
 * Takes a snapshot when a popup opens and shows it full screen behind the popup (dimmed, with grain) for as long as the
 * popup is up. Call it from inside the popup's content.
 */
@Composable
fun GlassBehindPopup(dim: Float, blur: Boolean = true, grain: Boolean = true) {
    val activity = LocalContext.current.glassActivity()
    DisposableEffect(Unit) {
        Glass.backdropGrain = grain
        Glass.hold(null, dim)
        onDispose { Glass.release(); Glass.backdropGrain = true }
    }
    if (blur && activity != null) LaunchedEffect(Unit) {
        Glass.capture(activity)?.let { Glass.hold(it, dim); Glass.release() }
    }
}

/** The full-screen frosted backdrop, drawn in the app's own window under every popup. Place once, on top of the page. */
@Composable
fun GlassBackdrop() {
    val snap = Glass.backdrop
    var shown by remember { mutableStateOf<Glass.Snapshot?>(null) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(snap) {
        if (snap != null) { shown = snap; fade.animateTo(1f, tween(200)) }
        else { fade.animateTo(0f, tween(160)); shown = null }
    }
    val s = shown ?: return
    val dim = Glass.backdropDim
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.drawBehind {
            drawSnapshot(s, s.origin)
            drawRect(Color.Black.copy(alpha = dim))
            if (Glass.backdropGrain) drawRect(Glass.grainBrush)
        },
    )
}
