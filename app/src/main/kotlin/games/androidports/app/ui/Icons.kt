package games.androidports.app.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The few icons that aren't in material-icons-core, drawn from Material's 24dp path data. */
object ApIcons {
    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    /** Rocket (Submit a Port): drawn as an outline, like the design options. */
    val Rocket: ImageVector by lazy {
        ImageVector.Builder("Rocket", 24.dp, 24.dp, 24f, 24f)
            .addPath(
                addPathNodes("M12,3c3.5,2 5,5.5 4.5,10l-2,2h-5l-2,-2C7,8.5 8.5,5 12,3Z M13.6,9.5a1.6,1.6 0,1 1,-3.2 0a1.6,1.6 0,1 1,3.2 0Z M9.5,15L7,17.5l0.5,3 2.5,-2 M14.5,15l2.5,2.5 -0.5,3 -2.5,-2"),
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }

    /** Upload (Submit a Port in the landscape top bar): an arrow rising out of a tray. */
    val Upload: ImageVector by lazy {
        ImageVector.Builder("Upload", 24.dp, 24.dp, 24f, 24f)
            .addPath(
                addPathNodes("M12,15V4 M7.5,8.5L12,4l4.5,4.5 M4,14v4a2,2 0,0 0,2 2h12a2,2 0,0 0,2 -2v-4"),
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }

    /** Light bulb (outline): Submit a port, i.e. suggest an idea. */
    val Lightbulb: ImageVector by lazy {
        ImageVector.Builder("Lightbulb", 24.dp, 24.dp, 24f, 24f)
            .addPath(
                addPathNodes("M9.5,18h5 M10.5,21h3 M12,3a6,6 0,0 0,-3.5 10.9c0.6,0.45 1,1.1 1,1.85V16h5v-0.25c0,-0.75 0.4,-1.4 1,-1.85A6,6 0,0 0,12 3z"),
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }

    /** Quick menu: four rounded tiles. */
    val QuickMenu: ImageVector by lazy {
        icon("QuickMenu", "M4,6a2,2 0,0 1,2 -2h3a2,2 0,0 1,2 2v3a2,2 0,0 1,-2 2H6a2,2 0,0 1,-2 -2z M13,6a2,2 0,0 1,2 -2h3a2,2 0,0 1,2 2v3a2,2 0,0 1,-2 2h-3a2,2 0,0 1,-2 -2z M4,15a2,2 0,0 1,2 -2h3a2,2 0,0 1,2 2v3a2,2 0,0 1,-2 2H6a2,2 0,0 1,-2 -2z M16.5,13a3.5,3.5 0,1 1,0 7a3.5,3.5 0,1 1,0 -7z")
    }

    /** Conical (Erlenmeyer) flask: Your Interests. */
    val Flask: ImageVector by lazy {
        icon("Flask", "M19.8,18.4L14,10.67V6.5l1.35,-1.69C15.61,4.48 15.38,4 14.96,4H9.04C8.62,4 8.39,4.48 8.65,4.81L10,6.5v4.17L4.2,18.4C3.71,19.06 4.18,20 5,20h14c0.82,0 1.29,-0.94 0.8,-1.6z")
    }

    /** Bin: uninstall. */
    val Delete: ImageVector by lazy {
        icon("Delete", "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z")
    }

    val Download: ImageVector by lazy {
        icon("Download", "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
    }

    val Gamepad: ImageVector by lazy {
        icon("Gamepad", "M15,7.5V2H9v5.5l3,3L15,7.5zM7.5,9H2v6h5.5l3,-3L7.5,9zM9,16.5V22h6v-5.5l-3,-3L9,16.5zM16.5,9l-3,3l3,3H22V9H16.5z")
    }
    val Tune: ImageVector by lazy {
        icon("Tune", "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6H13zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2H21zM15,9h2V7h4V5h-4V3h-2V9z")
    }
    val GridView: ImageVector by lazy {
        icon("GridView", "M3,3v8h8V3H3zM9,9H5V5h4V9zM3,13v8h8v-8H3zM9,19H5v-4h4V19zM13,3v8h8V3H13zM19,9h-4V5h4V9zM13,13v8h8v-8H13zM19,19h-4v-4h4V19z")
    }
    val ViewList: ImageVector by lazy {
        icon("ViewList", "M3,14h4v-4H3V14zM3,19h4v-4H3V19zM3,9h4V5H3V9zM8,14h13v-4H8V14zM8,19h13v-4H8V19zM8,5v4h13V5H8z")
    }
    /** Dual Screen: two screens stacked one above the other, drawn as outlines. */
    val DualScreen: ImageVector by lazy {
        icon("DualScreen", "M5,2h14v9H5z M7,4v5h10V4z M5,13h14v9H5z M7,15v5h10v-5z")
    }

    /** Swap screens: an arrow up and an arrow down, side by side. */
    val SwapVert: ImageVector by lazy {
        icon("SwapVert", "M16,17.01V10h-2v7.01h-3L15,21l4,-3.99h-3zM9,3L5,6.99h3V14h2V6.99h3L9,3z")
    }

    val Smartphone: ImageVector by lazy {
        icon("Smartphone", "M17,1.01L7,1C5.9,1 5,1.9 5,3v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3C19,1.9 18.1,1.01 17,1.01zM17,19H7V5h10V19z")
    }
    val Chip: ImageVector by lazy {
        icon("Chip", "M15,9H9v6h6V9zM13,13h-2v-2h2V13zM21,11V9h-2V7c0,-1.1 -0.9,-2 -2,-2h-2V3h-2v2h-2V3H9v2H7C5.9,5 5,5.9 5,7v2H3v2h2v2H3v2h2v2c0,1.1 0.9,2 2,2h2v2h2v-2h2v2h2v-2h2c1.1,0 2,-0.9 2,-2v-2h2v-2h-2v-2H21zM17,17H7V7h10V17z")
    }
    val Screen: ImageVector by lazy {
        icon("Screen", "M21,3H3c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h5v2h8v-2h5c1.1,0 1.99,-0.9 1.99,-2L23,5c0,-1.1 -0.9,-2 -2,-2zM21,17H3V5h18v12z")
    }
    val Undo: ImageVector by lazy {
        icon("Undo", "M12.5,8c-2.65,0 -5.05,0.99 -6.9,2.6L2,7v9h9l-3.62,-3.62c1.39,-1.16 3.16,-1.88 5.12,-1.88 3.54,0 6.55,2.31 7.6,5.5l2.37,-0.78C21.08,11.03 17.15,8 12.5,8z")
    }
    val Ram: ImageVector by lazy {
        icon("Ram", "M2,6h20v10H2V6zM4,8v6h16V8H4zM5,16h2v2H5v-2zM9,16h2v2H9v-2zM13,16h2v2h-2v-2zM17,16h2v2h-2v-2z")
    }
    val Tablet: ImageVector by lazy {
        icon("Tablet", "M18,0L6,0C4.34,0 3,1.34 3,3v18c0,1.66 1.34,3 3,3h12c1.66,0 3,-1.34 3,-3L21,3c0,-1.66 -1.34,-3 -3,-3zM14,22h-4v-1h4v1zM18.25,19L5.75,19L5.75,3h12.5v16z")
    }
    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5 1.41,-1.41L10,14.17l7.59,-7.59L19,8l-9,9z")
    }
    val Library: ImageVector by lazy {
        icon("Library", "M4,6H2v14c0,1.1 0.9,2 2,2h14v-2H4V6zM20,2H8c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,14.5v-9l6,4.5 -6,4.5z")
    }
    val Person: ImageVector by lazy {
        icon("Person", "M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z")
    }
    val Controller: ImageVector by lazy {
        icon("Controller", "M21,6H3c-1.1,0 -2,0.9 -2,2v8c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2zM11,13H8v3H6v-3H3v-2h3V8h2v3h3v2zM15.5,15c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zM19.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S18.67,9 19.5,9s1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z")
    }
    val Speed: ImageVector by lazy {
        icon("Speed", "M20.38,8.57l-1.23,1.85a8,8 0,0 1,-0.22 7.58H5.07A8,8 0,0 1,15.58 6.85l1.85,-1.23A10,10 0,0 0,3.35 19a2,2 0,0 0,1.72 1h13.85a2,2 0,0 0,1.74 -1,10 10,0 0,0 -0.27,-10.44zM10.59,15.41a2,2 0,0 0,2.83 0l5.66,-8.49 -8.49,5.66a2,2 0,0 0,0 2.83z")
    }
    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp", "M4,12l1.41,1.41L11,7.83V20h2V7.83l5.58,5.59L20,12l-8,-8 -8,8z")
    }
    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown", "M20,12l-1.41,-1.41L13,16.17V4h-2v12.17l-5.58,-5.59L4,12l8,8 8,-8z")
    }
    val StarBorder: ImageVector by lazy {
        icon("StarBorder", "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z")
    }
    val FavoriteBorder: ImageVector by lazy {
        icon(
            "FavoriteBorder",
            "M16.5,3c-1.74,0 -3.41,0.81 -4.5,2.09C10.91,3.81 9.24,3 7.5,3 4.42,3 2,5.42 2,8.5c0,3.78 3.4,6.86 8.55,11.54L12,21.35l1.45,-1.32C18.6,15.36 22,12.28 22,8.5 22,5.42 19.58,3 16.5,3zM12.1,18.55l-0.1,0.1 -0.1,-0.1C7.14,14.24 4,11.39 4,8.5 4,6.5 5.5,5 7.5,5c1.54,0 3.04,0.99 3.57,2.36h1.87C13.46,5.99 14.96,5 16.5,5c2,0 3.5,1.5 3.5,3.5 0,2.89 -3.14,5.74 -7.9,10.05z",
        )
    }
}

private const val ATOM_ORBIT_1 = "M20.2 20.2c2.04-2.03.02-7.36-4.5-11.9-4.54-4.52-9.87-6.54-11.9-4.5-2.04 2.03-.02 7.36 4.5 11.9 4.54 4.52 9.87 6.54 11.9 4.5Z"
private const val ATOM_ORBIT_2 = "M15.7 15.7c4.52-4.54 6.54-9.87 4.5-11.9-2.03-2.04-7.36-.02-11.9 4.5-4.52 4.54-6.54 9.87-4.5 11.9 2.03 2.04 7.36.02 11.9-4.5Z"

/** The atom from the website's header, in the logo's pink/purple gradient. */
@Composable
fun AtomIcon(size: Dp, modifier: Modifier = Modifier, tint: Brush = TitleBrush) {
    val paths = remember {
        listOf(ATOM_ORBIT_1, ATOM_ORBIT_2).map { PathParser().parsePathString(it).toPath() }
    }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.forEach { drawPath(it, tint, style = stroke) }
            drawCircle(tint, radius = 1.6f, center = Offset(12f, 12f))
        }
    }
}


/** Books on a shelf: two upright, one leaning, each with a band near the top. The Play (Library) icon. */
@Composable
fun BooksIcon(size: Dp, modifier: Modifier = Modifier, tint: Brush = TitleBrush) {
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val s = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val r = androidx.compose.ui.geometry.CornerRadius(1f)
            drawRoundRect(tint, Offset(4f, 3.5f), androidx.compose.ui.geometry.Size(4f, 17f), r, style = s)
            drawRoundRect(tint, Offset(10f, 3.5f), androidx.compose.ui.geometry.Size(4f, 17f), r, style = s)
            val leaning = androidx.compose.ui.graphics.Path().apply {
                moveTo(15.6f, 5.2f); lineTo(19.3f, 4.2f); lineTo(22.3f, 19.6f); lineTo(18.6f, 20.6f); close()
            }
            drawPath(leaning, tint, style = s)
            // The bands, high on each spine.
            drawLine(tint, Offset(4f, 7f), Offset(8f, 7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(tint, Offset(10f, 7f), Offset(14f, 7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(tint, Offset(16.3f, 8.3f), Offset(19.8f, 7.4f), strokeWidth = 2f, cap = StrokeCap.Round)
        }
    }
}

/** Paper with a pen across the corner: the "report" icon. */
@Composable
fun ReportIcon(size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val s = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Paper (open at the bottom-right where the pen sits)
            val paper = androidx.compose.ui.graphics.Path().apply {
                moveTo(12f, 3.5f); lineTo(5.5f, 3.5f)
                quadraticBezierTo(3.5f, 3.5f, 3.5f, 5.5f)
                lineTo(3.5f, 18.5f)
                quadraticBezierTo(3.5f, 20.5f, 5.5f, 20.5f)
                lineTo(16.5f, 20.5f)
                quadraticBezierTo(18.5f, 20.5f, 18.5f, 18.5f)
                lineTo(18.5f, 13f)
            }
            drawPath(paper, tint, style = s)
            drawLine(tint, Offset(7f, 9f), Offset(12f, 9f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(tint, Offset(7f, 13f), Offset(11f, 13f), strokeWidth = 2f, cap = StrokeCap.Round)
            // Pen
            val pen = androidx.compose.ui.graphics.Path().apply {
                moveTo(11.5f, 17.5f); lineTo(12f, 15f); lineTo(19.5f, 7.5f)
                quadraticBezierTo(20.6f, 6.4f, 21.6f, 7.4f)
                quadraticBezierTo(22.6f, 8.4f, 21.5f, 9.5f)
                lineTo(14f, 17f); close()
            }
            drawPath(pen, tint, style = s)
        }
    }
}

/** Six-sided die, for "random game". */
@Composable
fun DiceIcon(size: Dp, tint: Color, modifier: Modifier = Modifier, brush: Brush? = null, fill: Float = 0f) {
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val b = brush ?: SolidColor(tint)
            if (fill > 0.01f) drawRoundRect(
                Brush.linearGradient(listOf(SitePink, SitePurple), start = Offset(3.5f, 3.5f), end = Offset(20.5f, 20.5f)), alpha = fill, topLeft = Offset(3.5f, 3.5f), size = androidx.compose.ui.geometry.Size(17f, 17f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )
            drawRoundRect(
                b, topLeft = Offset(3.5f, 3.5f), size = androidx.compose.ui.geometry.Size(17f, 17f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f), style = Stroke(width = 2f),
            )
            listOf(8.3f to 8.3f, 15.7f to 8.3f, 12f to 12f, 8.3f to 15.7f, 15.7f to 15.7f).forEach { (x, y) ->
                drawCircle(b, radius = 1.3f, center = Offset(x, y))
            }
        }
    }
}

/**
 * The app's wordmark, PORT/\L: light, widely spaced capitals with a thin /\ standing in for the A, sitting a touch
 * closer to the T than to the L. One pink-to-blue gradient runs across the whole word (or a single [color]).
 */
@Composable
fun PortalWordmark(
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    /** Play the entrance once: PORT comes into focus, a spark traces the /\ as it draws itself, then the L comes into focus. */
    animateIn: Boolean = false,
    /** How long the entrance waits before starting (ms), counted from when [play] turns true. */
    startDelayMs: Long = 250,
    /** The entrance waits (hidden) until this is true, so it can follow other animations exactly. */
    play: Boolean = true,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val style = androidx.compose.ui.text.TextStyle(
        fontSize = fontSize, fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        letterSpacing = androidx.compose.ui.unit.TextUnit(0.18f, androidx.compose.ui.unit.TextUnitType.Em),
    )
    val port = remember(fontSize, density) { measurer.measure("PORT", style) }
    val ell = remember(fontSize, density) { measurer.measure("L", style.copy(letterSpacing = 0.sp)) }
    val fs = with(density) { fontSize.toPx() }
    // Letter spacing puts half a space after the T; the /\ starts a little past it, the L a little further out.
    val ax = port.size.width + 0.07f * fs
    val aw = 0.68f * fs
    val lx = ax + aw + 0.22f * fs
    val totalW = lx + ell.size.width
    val h = maxOf(port.size.height, ell.size.height).toFloat()
    val baseline = port.firstBaseline
    val brush = remember(color, totalW) {
        if (color != null) SolidColor(color)
        else Brush.horizontalGradient(listOf(Color(0xFFFF5BB8), Color(0xFFC06BFF), Color(0xFF7A8CFF)), startX = 0f, endX = totalW)
    }
    // Milliseconds into the entrance (stays at the end when not animating). Three beats, about 2 s in all:
    // PORT comes into focus, a spark traces the /\ as it draws itself, then the L comes into focus.
    val intro = remember { androidx.compose.animation.core.Animatable(if (animateIn) 0f else INTRO_MS) }
    if (animateIn) androidx.compose.runtime.LaunchedEffect(play) {
        if (!play || intro.value > 0f) return@LaunchedEffect
        kotlinx.coroutines.delay(startDelayMs)
        intro.animateTo(INTRO_MS, androidx.compose.animation.core.tween(INTRO_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
    }
    val chevron = remember(ax, aw, baseline, fs) {
        androidx.compose.ui.graphics.Path().apply {
            moveTo(ax, baseline); lineTo(ax + aw / 2f, baseline - 0.71f * fs); lineTo(ax + aw, baseline)
        }
    }
    val measure = remember(chevron) { androidx.compose.ui.graphics.PathMeasure().apply { setPath(chevron, false) } }
    val partial = remember { androidx.compose.ui.graphics.Path() }
    // 0..1 through one beat, from [start] for [length] ms.
    fun beat(ms: Float, start: Float, length: Float) = ((ms - start) / length).coerceIn(0f, 1f)
    fun easeOut(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)
    fun easeInOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f
    // PORT and the L each have their own layer so each can be blurred while it comes into focus (Android 12+, where
    // blur exists; older versions just fade and settle). The /\ is drawn on a layer of its own. Each layer is drawn in
    // white and then coloured with the same gradient, so it still flows across the whole word.
    androidx.compose.foundation.layout.Box(
        modifier.size(with(density) { totalW.toDp() }, with(density) { h.toDp() })
            // Read aloud as "Portal", not letter by letter.
            .semantics { contentDescription = "Portal" },
    ) {
    Canvas(
        Modifier.matchParentSize().graphicsLayer {
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            val blur = (1f - easeOut(beat(intro.value, 100f, 700f))) * 0.11f * fs
            renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && blur > 0.3f)
                androidx.compose.ui.graphics.BlurEffect(blur, blur, androidx.compose.ui.graphics.TileMode.Decal) else null
        },
    ) {
        // 1. PORT comes into focus: fades in while settling from slightly larger (and sharpening, on Android 12+).
        val p = easeOut(beat(intro.value, 100f, 700f))
        if (p > 0f) {
            val s = 1.08f - 0.08f * p
            scale(s, s, pivot = Offset(port.size.width / 2f, baseline - 0.35f * fs)) {
                drawText(port, Color.White, topLeft = Offset.Zero, alpha = p)
            }
            drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
        }
    }
    // 3. Once the /\ is done, the L comes into focus the same way PORT did, on its own layer so its blur is its own.
    Canvas(
        Modifier.matchParentSize().graphicsLayer {
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            val blur = (1f - easeOut(beat(intro.value, L_START, 700f))) * 0.11f * fs
            renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && blur > 0.3f)
                androidx.compose.ui.graphics.BlurEffect(blur, blur, androidx.compose.ui.graphics.TileMode.Decal) else null
        },
    ) {
        val l = easeOut(beat(intro.value, L_START, 700f))
        if (l > 0f) {
            val s = 1.08f - 0.08f * l
            scale(s, s, pivot = Offset(lx + ell.size.width / 2f, baseline - 0.35f * fs)) {
                drawText(ell, Color.White, topLeft = Offset(lx, 0f), alpha = l)
            }
            drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
        }
    }
    Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
        val ms = intro.value
        fun step(start: Float, length: Float) = beat(ms, start, length)
        // 2. The /\ draws itself, up the left side, over the top and down, with a spark at its tip.
        val d = easeInOut(step(800f, 550f))
        val stroke = Stroke(width = 0.06f * fs, join = StrokeJoin.Miter, cap = StrokeCap.Butt)
        if (d >= 1f) drawPath(chevron, Color.White, style = stroke)
        else if (d > 0f) {
            partial.reset()
            measure.getSegment(0f, measure.length * d, partial, true)
            drawPath(partial, Color.White, style = stroke)
        }
        drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
        // The spark rides the tip of the /\ while it's drawn, then fades as it reaches the end.
        if (d > 0f && d < 1f) {
            val tip = measure.getPosition(measure.length * d)
            val fadeOut = if (d > 0.9f) (1f - d) / 0.1f else 1f
            val r = 0.07f * fs
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFFF5BB8).copy(alpha = 0.7f * fadeOut), 0.5f to Color(0xFFC06BFF).copy(alpha = 0.35f * fadeOut), 1f to Color.Transparent,
                    center = tip, radius = r * 3.2f,
                ),
                radius = r * 3.2f, center = tip,
            )
            drawCircle(Color.White.copy(alpha = fadeOut), radius = r, center = tip)
        }
    }
    }
}

private const val L_START = 1350f // the moment the /\ finishes drawing
private const val INTRO_MS = 2050f
