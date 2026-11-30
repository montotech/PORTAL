package games.androidports.app.ui

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import games.androidports.app.ThemeMode

// Palette taken from the androidports.games website: near-black violet background with a
// purple glow, magenta headings, violet buttons. Accent colours are shared by both themes;
// everything that has to change between dark and light lives in ApColors.
val Accent = Color(0xFF9B7BFF)
val Magenta = Color(0xFFD946B5)
val OnAccent = Color(0xFF14091F)

/** Card accents from the website's Explore block (Games, Handhelds, Compatibility, Collections). */
val SitePink = Color(0xFFFF2E9F)
val SiteGreen = Color(0xFF22C55E)
val SiteBlue = Color(0xFF2D7FF9)
val SitePurple = Color(0xFF9C2FE1)
val SiteAmber = Color(0xFFF59E0B)
val SiteCyan = Color(0xFF06B6D4)

/** The site's buy-button gradient. */
val BuyBrush = Brush.horizontalGradient(listOf(SitePink, SitePurple))
val TitleBrush = Brush.horizontalGradient(listOf(Color(0xFFE040A8), Color(0xFFA64DF0)))
/** Download / primary buttons use the same pink-to-purple as the website. */
val ButtonBrush = TitleBrush

@Immutable
class ApColors(
    val dark: Boolean,
    val text: Color,
    val muted: Color,
    val accentSoft: Color,
    val cardBg: Color,
    val tagBg: Color,
    val fieldBg: Color,
    val outline: Color,
    val good: Color,
    val pink: Color,
    val pillSelectedBg: Color,
    val pillSelectedFg: Color,
    val dockBg: Color,
    val sheetBg: Color,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val glowPurple: Color,
    val glowPink: Color,
)

private val DarkAp = ApColors(
    dark = true,
    text = Color(0xFFEDE6FA),
    muted = Color(0xFFB8B0C8),
    accentSoft = Color(0xFFC4B0FF),
    cardBg = Color(0xB30F0819),
    tagBg = Color(0x26FFFFFF),
    fieldBg = Color(0x33FFFFFF),
    outline = Color(0x40FFFFFF),
    good = Color(0xFF34D399),
    pink = Color(0xFFF081CF),
    pillSelectedBg = Color.White,
    pillSelectedFg = OnAccent,
    dockBg = Color(0xF20B0614),
    sheetBg = Color(0xFF120A1E),
    bgTop = Color(0xFF020104),
    bgMid = Color(0xFF0B0416),
    bgBottom = Color(0xFF030106),
    glowPurple = Color(0x4D3D1A8F),
    glowPink = Color(0x26D946B5),
)

private val LightAp = ApColors(
    dark = false,
    text = Color(0xFF1E1230),
    muted = Color(0xFF5F5575),
    accentSoft = Color(0xFF6D4AD6),
    cardBg = Color(0xCCFFFFFF),
    tagBg = Color(0x1F4A2A7A),
    fieldBg = Color(0xCCFFFFFF),
    outline = Color(0x334A2A7A),
    good = Color(0xFF059669),
    pink = Color(0xFFC026A0),
    pillSelectedBg = Color(0xFF2A1245),
    pillSelectedFg = Color.White,
    dockBg = Color(0xF2FFFFFF),
    sheetBg = Color(0xFFFBF8FF),
    bgTop = Color(0xFFFAF6FF),
    bgMid = Color(0xFFEFE5FF),
    bgBottom = Color(0xFFFCF3FB),
    glowPurple = Color(0x4D9B7BFF),
    glowPink = Color(0x33F081CF),
)

val LocalAp = staticCompositionLocalOf { DarkAp }

// Theme-aware colours. They read like constants at the call site but resolve per theme.
val Muted: Color @Composable get() = LocalAp.current.muted
val AccentSoft: Color @Composable get() = LocalAp.current.accentSoft
val CardBg: Color @Composable get() = LocalAp.current.cardBg
val TagBg: Color @Composable get() = LocalAp.current.tagBg
val Good: Color @Composable get() = LocalAp.current.good
val Pink: Color @Composable get() = LocalAp.current.pink
val ThemeText: Color @Composable get() = LocalAp.current.text

private val DarkScheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    background = Color(0xFF05020A),
    onBackground = Color(0xFFEDE6FA),
    surface = Color(0xFF120A1E),
    onSurface = Color(0xFFEDE6FA),
    surfaceVariant = Color(0xFF1A1127),
    onSurfaceVariant = Color(0xFFB8B0C8),
    secondaryContainer = Color(0xFF2E2547),
    onSecondaryContainer = Color(0xFFEDE6FA),
    outline = Color(0xFF5A4B72),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF7A55E8),
    onPrimary = Color.White,
    background = Color(0xFFFAF6FF),
    onBackground = Color(0xFF1E1230),
    surface = Color.White,
    onSurface = Color(0xFF1E1230),
    surfaceVariant = Color(0xFFEAE0FA),
    onSurfaceVariant = Color(0xFF5F5575),
    secondaryContainer = Color(0xFFE4DAF8),
    onSecondaryContainer = Color(0xFF1E1230),
    outline = Color(0xFF9B8FB5),
)

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.Dark -> true
    ThemeMode.Light -> false
    ThemeMode.System -> isSystemInDarkTheme()
}

/**
 * The Surface sets the default text colour (without it Text falls back to black).
 * Material's default body style carries a fixed 24sp line height, which made every smaller
 * piece of text look double-spaced, so line height is set relative to the font size instead.
 * The stretchy Android 12 overscroll effect is switched off so cover art is never distorted.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = isDarkTheme(mode)
    val ap = if (dark) DarkAp else LightAp
    // Material buttons, switches and icon buttons normally pad themselves out to a 48dp touch box. That invisible box is
    // what the controller selector outlined, so it looked bigger and a different shape than the button (the back arrow,
    // Settings' Refresh catalog / Relaunch). Without it the selector hugs what you see.
    CompositionLocalProvider(
        LocalAp provides ap, LocalOverscrollConfiguration provides null,
        androidx.compose.material3.LocalMinimumInteractiveComponentSize provides 0.dp,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
            Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent, contentColor = ap.text) {
                ProvideTextStyle(LocalTextStyle.current.merge(TextStyle(lineHeight = 1.3.em, letterSpacing = 0.sp))) { content() }
            }
        }
    }
}

/**
 * Dark violet gradient with two slowly drifting glows (purple, with a hint of pink). [simple] (Potato Mode): the same
 * slow drift, redrawn about 4 times a second instead of 10, and only the purple glow's single gradient over the page
 * gradient (the pink one is left still).
 */
@Composable
fun AnimatedBackground(animated: Boolean, modifier: Modifier = Modifier, simple: Boolean = false) {
    val ap = LocalAp.current
    // The glow drifts very slowly, so ~10 updates a second looks the same as 60-120 and costs a fraction of it.
    // It also holds still while something scrolls or a page slides in, and stops entirely when the app isn't on screen.
    val phase = remember { mutableFloatStateOf(0.5f) }
    if (animated) {
        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                var t = (phase.floatValue * 20000f).toLong()
                val step = if (simple) 250L else 100L
                while (true) {
                    kotlinx.coroutines.delay(step)
                    if (android.os.SystemClock.uptimeMillis() - BackgroundMotion.lastMotion < 450) continue
                    t += step
                    // 0 -> 1 over 20 s, then back, like the old reversing animation.
                    val c = (t % 40000L) / 20000f
                    phase.floatValue = if (c <= 1f) c else 2f - c
                }
            }
        }
    }
    Box(
        modifier
            .background(Brush.verticalGradient(listOf(ap.bgTop, ap.bgMid, ap.bgBottom)))
            .drawBehind {
                val t = phase.floatValue
                val w = size.width
                val h = size.height
                val r = maxOf(w, h) * 0.8f
                drawRect(
                    Brush.radialGradient(
                        listOf(ap.glowPurple, Color.Transparent),
                        center = Offset(w * (0.15f + 0.7f * t), h * (0.10f + 0.25f * t)),
                        radius = r,
                    ),
                )
                // (Simple: the pink glow stays put in its corner.)
                val tp = if (simple) 0.5f else t
                drawRect(
                    Brush.radialGradient(
                        listOf(ap.glowPink, Color.Transparent),
                        center = Offset(w * (0.90f - 0.7f * tp), h * (0.90f - 0.3f * tp)),
                        radius = r * 0.85f,
                    ),
                )
            },
    )
}

/** Tells the animated background when the user is scrolling or a page is changing, so it can hold still. */
object BackgroundMotion {
    @Volatile var lastMotion: Long = 0L
    fun poke() { lastMotion = android.os.SystemClock.uptimeMillis() }

    /** Attach with Modifier.nestedScroll: notes every scroll and fling underneath without taking any of it. */
    val scrollWatcher = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            poke(); return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            poke(); return Offset.Zero
        }
    }
}
