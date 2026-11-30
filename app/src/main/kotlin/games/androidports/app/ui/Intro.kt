package games.androidports.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * The first-time intro into Home, right after setup ("Assemble"): the page builds itself piece by piece. The top dock
 * slides down, the logo comes into focus, Featured swings in from the right, the rails rise one after another, and the
 * bottom dock pops up last.
 *
 * [LocalIntro] gives the intro's clock in milliseconds: below 0 while the setup window is still open (everything that
 * takes part is hidden), then counting up to [INTRO_END_MS], where it stays (everything in place) for good.
 */
val LocalIntro = staticCompositionLocalOf<(() -> Float)?> { null }

const val INTRO_END_MS = 1800f

/** When each piece starts (ms) and how it moves in. */
object IntroAt {
    const val TOP_BAR = 0f
    const val TITLE = 150f
    const val FEATURED = 400f
    /** The first rail; each one after it starts [RAIL_STEP] ms later. */
    const val RAILS = 650f
    const val RAIL_STEP = 150f
    const val BOTTOM_DOCK = 1050f
}

enum class IntroMove { FromTop, Focus, FromRight, Up, DockUp }

/**
 * Takes part in the intro: hidden until [startMs], then moves in over [durationMs] as [move] describes. Once the intro
 * has played it's a plain, fully shown layer.
 */
fun Modifier.introIn(startMs: Float, move: IntroMove, durationMs: Float = 550f): Modifier = this.composed {
    val clock = LocalIntro.current ?: return@composed Modifier
    Modifier.graphicsLayer {
        val now = clock()
        if (now >= INTRO_END_MS) return@graphicsLayer
        if (now < 0f) { alpha = 0f; return@graphicsLayer }
        val t = ((now - startMs) / durationMs).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) * (1f - t)
        alpha = if (move == IntroMove.DockUp) (t * 2.5f).coerceAtMost(1f) else e
        when (move) {
            IntroMove.FromTop -> translationY = -(1f - e) * 30.dp.toPx()
            IntroMove.Up -> translationY = (1f - e) * 18.dp.toPx()
            IntroMove.FromRight -> {
                translationX = (1f - e) * 60.dp.toPx()
                val s = 0.96f + 0.04f * e; scaleX = s; scaleY = s
            }
            IntroMove.Focus -> {
                val s = 1.06f - 0.06f * e; scaleX = s; scaleY = s
                // Sharpens as it comes in (Android 12+, where blur exists).
                val blur = (1f - e) * 6.dp.toPx()
                renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && blur > 0.5f)
                    androidx.compose.ui.graphics.BlurEffect(blur, blur, androidx.compose.ui.graphics.TileMode.Decal) else null
            }
            IntroMove.DockUp -> {
                // Springs up with a small overshoot.
                val c1 = 1.70158f
                val c3 = c1 + 1f
                val x = t - 1f
                val back = 1f + c3 * x * x * x + c1 * x * x
                translationY = (1f - back) * 70.dp.toPx()
            }
        }
    }
}
