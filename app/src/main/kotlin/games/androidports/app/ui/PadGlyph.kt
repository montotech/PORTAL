package games.androidports.app.ui

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.ButtonTone
import games.androidports.app.ControllerStyle
import games.androidports.app.PadButton

private val XboxA = Color(0xFF2FA84F)
private val XboxB = Color(0xFFD8352A)
private val XboxX = Color(0xFF2F6FDE)
private val XboxY = Color(0xFFE8B923)
private val PsBody = Color(0xFF1F2430)
private val PsCross = Color(0xFF6C9BEF)
private val PsCircle = Color(0xFFF06B6B)
private val PsSquare = Color(0xFFE87DC4)
private val PsTriangle = Color(0xFF4FD18B)
private val Plastic = Color(0xFF3B3F4A)
// Super Nintendo face buttons (the PAL / Japanese pad: red A, yellow B, blue X, green Y).
private val SnesA = Color(0xFFCC0E12)
private val SnesB = Color(0xFFEBC10C)
private val SnesX = Color(0xFF0D4FC4)
private val SnesY = Color(0xFF2C8C55)
// Light: an inverted grey, like the app's light mode.
private val LightBody = Color(0xFFE4E6EC)
private val LightInk = Color(0xFF2B2F38)
private val MonoInk = Color(0xFFE8EAF0)

/** The button colouring for each controller style, from Settings (Color unless changed). */
val LocalButtonTones = androidx.compose.runtime.staticCompositionLocalOf<(ControllerStyle) -> ButtonTone> { { ButtonTone.Color } }

/** A soft, fixed highlight from the top-left, like light on glossy plastic. Drawn over the button colour, under the label. */
private val Shine = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.32f),
    0.45f to Color.White.copy(alpha = 0.06f),
    0.6f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.18f),
)

/** A controller button drawn the way it looks on the chosen pad: coloured Xbox faces, PlayStation symbols, grey Nintendo faces, pill-shaped shoulders. */
@Composable
fun PadGlyph(button: PadButton, style: ControllerStyle, size: Dp = 26.dp, modifier: Modifier = Modifier, tone: ButtonTone? = null) {
    val label = button.label(style)
    val t = tone ?: LocalButtonTones.current(style)
    val light = t == ButtonTone.Light
    val body = if (light) LightBody else Plastic
    val ink = if (light) LightInk else Color.White
    if (button.isStick) {
        // Stick clicks are round buttons too, in the same grey as the shoulders.
        Box(modifier.size(size).clip(CircleShape).background(body).background(Shine), contentAlignment = Alignment.Center) {
            Text(label, color = ink, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.36f).sp, maxLines = 1)
        }
    } else if (button.isFace && style == ControllerStyle.Xbox) {
        GlossyXboxFace(button, label, size, modifier, t)
    } else if (button.isFace && style == ControllerStyle.Nintendo) {
        SnesFace(button, label, size, modifier, t)
    } else if (button.isFace && style == ControllerStyle.PlayStation) {
        SoftPsFace(button, size, modifier, t)
    } else if (button.isFace) {
        Box(modifier.size(size).clip(CircleShape).background(faceColor(button, style, t)).background(Shine), contentAlignment = Alignment.Center) {
            if (style == ControllerStyle.PlayStation) PsSymbol(button, size * 0.5f, t)
            else Text(label, color = ink, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.5f).sp, maxLines = 1)
        }
    } else {
        // Shoulders, triggers, sticks, View/Menu: a grey capsule, a little wider than tall.
        Box(
            modifier.height(size * 0.82f).widthIn(min = size * 1.5f).clip(RoundedCornerShape(50)).background(body).background(Shine).padding(horizontal = size * 0.22f),
            contentAlignment = Alignment.Center,
        ) {
            // PlayStation: the classic PS2 symbols, a flat bar for Select and a right-pointing triangle for Start.
            if (style == ControllerStyle.PlayStation && (button == PadButton.Select || button == PadButton.Start)) {
                Canvas(Modifier.size(width = size * 0.6f, height = size * 0.42f)) {
                    val w = this.size.width; val h = this.size.height
                    if (button == PadButton.Select) {
                        val bh = h * 0.42f
                        drawRoundRect(ink, Offset(w * 0.12f, (h - bh) / 2f), Size(w * 0.76f, bh), androidx.compose.ui.geometry.CornerRadius(bh * 0.3f))
                    } else {
                        val tw = h * 0.9f
                        val x = (w - tw) / 2f
                        drawPath(Path().apply { moveTo(x, h * 0.05f); lineTo(x + tw, h / 2f); lineTo(x, h * 0.95f); close() }, ink)
                    }
                }
            } else Text(label, color = ink, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp, maxLines = 1)
        }
    }
}

// Glossy Xbox faces, like the real jelly-plastic buttons: a deeper colour at the rim, lighter in the middle, a tinted
// letter set into it, and a bright reflection across the top.
private val GlossA = Color(0xFF7DB534)
private val GlossB = Color(0xFFD9283A)
private val GlossX = Color(0xFF2A86DA)
private val GlossY = Color(0xFFF2A922)

@Composable
private fun GlossyXboxFace(button: PadButton, label: String, size: Dp, modifier: Modifier, tone: ButtonTone = ButtonTone.Color) {
    // Mono and Light get the same jelly look, in grey or light grey.
    val base = when (tone) {
        ButtonTone.Mono -> Color(0xFF5A5F6B)
        ButtonTone.Light -> Color(0xFFD4D8E0)
        ButtonTone.Color -> when (button) { PadButton.A -> GlossA; PadButton.B -> GlossB; PadButton.X -> GlossX; else -> GlossY }
    }
    val light = androidx.compose.ui.graphics.lerp(base, Color.White, 0.35f)
    val deep = androidx.compose.ui.graphics.lerp(base, Color.Black, 0.45f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = this.size.minDimension / 2f
            val c = center
            // A dark seat round the button.
            drawCircle(Color.Black.copy(alpha = 0.275f), r, c)
            val body = r * 0.95f
            // The jelly: light in the lower middle (light passing through), deep at the rim.
            drawCircle(
                Brush.radialGradient(0f to light, 0.55f to base, 1f to deep, center = Offset(c.x, c.y + body * 0.25f), radius = body * 1.15f),
                body, c,
            )
            // A thin bright rim on the lower edge, where light comes back out of the plastic.
            drawArc(
                light.copy(alpha = 0.7f), 20f, 140f, false,
                Offset(c.x - body * 0.9f, c.y - body * 0.9f), Size(body * 1.8f, body * 1.8f),
                style = Stroke(width = body * 0.07f, cap = StrokeCap.Round),
            )
            // The gloss: a soft white cap across the top half, and a small sharp highlight.
            drawOval(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.6f), 1f to Color.White.copy(alpha = 0.04f), startY = c.y - body * 0.88f, endY = c.y + body * 0.05f),
                Offset(c.x - body * 0.7f, c.y - body * 0.88f), Size(body * 1.4f, body * 0.92f),
            )
            drawOval(Color.White.copy(alpha = 0.85f), Offset(c.x + body * 0.28f, c.y - body * 0.72f), Size(body * 0.26f, body * 0.14f))
        }
        // The letter, tinted and set into the plastic.
        Text(
            label, color = if (tone == ButtonTone.Light) LightInk.copy(alpha = 0.85f) else androidx.compose.ui.graphics.lerp(base, Color.White, 0.6f), fontWeight = FontWeight.Black,
            fontSize = (size.value * 0.5f).sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(
                if (tone == ButtonTone.Light) Color.White.copy(alpha = 0.7f) else deep.copy(alpha = 0.8f), Offset(0f, size.value * 0.04f), size.value * 0.08f,
            )),
        )
    }
}

/**
 * Super Nintendo faces: solid, glossy plastic domes with a dark rim, lighter toward the top, a bright lip along the
 * top edge and a little shade at the bottom.
 */
@Composable
private fun SnesFace(button: PadButton, label: String, size: Dp, modifier: Modifier, tone: ButtonTone = ButtonTone.Color) {
    // Mono and Light: the same plastic dome, in grey or light grey.
    val base = when (tone) {
        ButtonTone.Mono -> Plastic
        ButtonTone.Light -> LightBody
        ButtonTone.Color -> when (button) { PadButton.A -> SnesA; PadButton.B -> SnesB; PadButton.X -> SnesX; else -> SnesY }
    }
    val rim = when (tone) { ButtonTone.Color -> Color(0xFF18203A); ButtonTone.Mono -> Color(0xFF1C1E24); ButtonTone.Light -> Color(0xFF9EA3AE) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = this.size.minDimension / 2f
            val c = center
            // The dark rim the dome sits in.
            drawCircle(rim, r, c)
            val body = r * 0.94f
            // The dome: lighter toward the top, a touch deeper at the bottom.
            drawCircle(
                Brush.verticalGradient(
                    0f to androidx.compose.ui.graphics.lerp(base, Color.White, 0.22f), 0.45f to base, 1f to androidx.compose.ui.graphics.lerp(base, Color.Black, 0.18f),
                    startY = c.y - body, endY = c.y + body,
                ),
                body, c,
            )
            // The bright lip along the top edge.
            drawArc(
                Color.White.copy(alpha = 0.14f), 205f, 130f, false,
                Offset(c.x - body * 0.84f, c.y - body * 0.84f), Size(body * 1.68f, body * 1.68f),
                style = Stroke(width = body * 0.1f, cap = StrokeCap.Round),
            )
            // A soft sheen across the upper half.
            drawOval(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 1f to Color.Transparent, startY = c.y - body * 0.75f, endY = c.y),
                Offset(c.x - body * 0.6f, c.y - body * 0.75f), Size(body * 1.2f, body * 0.75f),
            )
        }
        Text(
            label, color = if (tone == ButtonTone.Light) LightInk else Color.White.copy(alpha = 0.92f), fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.46f).sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(
                if (tone == ButtonTone.Light) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.22f), Offset(0f, size.value * 0.02f), size.value * 0.04f,
            )),
        )
    }
}

// PlayStation's soft faces: matte charcoal, gently domed, with thin pastel symbols.
private val PsSoftTriangle = Color(0xFF45C7B4)
private val PsSoftCircle = Color(0xFFF2737D)
private val PsSoftSquare = Color(0xFFE8A0CF)
private val PsSoftCross = Color(0xFFA4C6EC)

/** A soft PlayStation face: matte charcoal, lit softly from above, with a thin pastel symbol. */
@Composable
private fun SoftPsFace(button: PadButton, size: Dp, modifier: Modifier, tone: ButtonTone = ButtonTone.Color) {
    val color = when (tone) {
        ButtonTone.Mono -> MonoInk
        ButtonTone.Light -> LightInk
        ButtonTone.Color -> when (button) { PadButton.A -> PsSoftCross; PadButton.B -> PsSoftCircle; PadButton.X -> PsSoftSquare; else -> PsSoftTriangle }
    }
    // Light: the same soft dome in light grey (Color and Mono share the charcoal one).
    val dome = if (tone == ButtonTone.Light) listOf(Color(0xFFF4F5F8), Color(0xFFE0E3E9), Color(0xFFC3C7D0))
        else listOf(Color(0xFF50545D), Color(0xFF34373F), Color(0xFF1F2128))
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        // A faint dark seat, then the matte dome lit from the top.
        drawCircle(Color.Black.copy(alpha = 0.25f), r, c)
        val body = r * 0.95f
        drawCircle(
            Brush.radialGradient(0f to dome[0], 0.6f to dome[1], 1f to dome[2], center = Offset(c.x, c.y - body * 0.45f), radius = body * 1.5f),
            body, c,
        )
        // A soft, wide highlight (no hard shine).
        drawOval(
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 1f to Color.Transparent, startY = c.y - body * 0.85f, endY = c.y + body * 0.1f),
            Offset(c.x - body * 0.72f, c.y - body * 0.85f), Size(body * 1.44f, body * 0.95f),
        )
        // The symbol: thin pastel lines.
        val w = body * 1.0f
        val sw = w * 0.12f
        val s = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val half = w / 2f
        when (button) {
            PadButton.A -> {
                val i = half * 0.68f
                drawLine(color, Offset(c.x - i, c.y - i), Offset(c.x + i, c.y + i), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(c.x + i, c.y - i), Offset(c.x - i, c.y + i), strokeWidth = sw, cap = StrokeCap.Round)
            }
            // The circle a little bigger again: at the same scale as the others it looked small.
            PadButton.B -> drawCircle(color, half * 0.82f, c, style = s)
            PadButton.X -> {
                val e = half * 0.66f
                drawRect(color, Offset(c.x - e, c.y - e), Size(e * 2f, e * 2f), style = s)
            }
            else -> {
                val e = half * 0.77f
                drawPath(Path().apply {
                    moveTo(c.x, c.y - e * 0.95f); lineTo(c.x + e, c.y + e * 0.7f); lineTo(c.x - e, c.y + e * 0.7f); close()
                }, color, style = s)
            }
        }
    }
}

private fun faceColor(b: PadButton, style: ControllerStyle, tone: ButtonTone): Color = when {
    tone == ButtonTone.Light -> LightBody
    tone == ButtonTone.Mono -> if (style == ControllerStyle.PlayStation) PsBody else Plastic
    style == ControllerStyle.Xbox -> when (b) { PadButton.A -> XboxA; PadButton.B -> XboxB; PadButton.X -> XboxX; else -> XboxY }
    style == ControllerStyle.PlayStation -> PsBody
    else -> when (b) { PadButton.A -> SnesA; PadButton.B -> SnesB; PadButton.X -> SnesX; else -> SnesY }
}

@Composable
private fun PsSymbol(b: PadButton, size: Dp, tone: ButtonTone = ButtonTone.Color) {
    val color = when (tone) {
        ButtonTone.Light -> LightInk
        ButtonTone.Mono -> MonoInk
        ButtonTone.Color -> when (b) { PadButton.A -> PsCross; PadButton.B -> PsCircle; PadButton.X -> PsSquare; else -> PsTriangle }
    }
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val s = Stroke(width = w * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (b) {
            // The cross is drawn a little smaller and the circle a little larger than the box, so they look balanced.
            PadButton.A -> {
                val i = w * 0.14f
                drawLine(color, Offset(i, i), Offset(w - i, w - i), strokeWidth = s.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w - i, i), Offset(i, w - i), strokeWidth = s.width, cap = StrokeCap.Round)
            }
            PadButton.B -> drawCircle(color, radius = w * 0.58f - s.width / 2, style = s)
            PadButton.X -> drawRect(color, topLeft = Offset(s.width / 2, s.width / 2), size = Size(w - s.width, w - s.width), style = s)
            else -> {
                val p = Path().apply { moveTo(w / 2, s.width / 2); lineTo(w - s.width / 2, w - s.width / 2); lineTo(s.width / 2, w - s.width / 2); close() }
                drawPath(p, color, style = s)
            }
        }
    }
}

/** The D-pad, drawn as a grey cross with the left and right arms lit (for "browse" hints). */
@Composable
fun DpadGlyph(size: Dp = 18.dp, lit: Color = Color.White, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val arm = w * 0.36f
        val c = (w - arm) / 2f
        val r = androidx.compose.ui.geometry.CornerRadius(w * 0.08f)
        drawRoundRect(Plastic, Offset(c, 0f), Size(arm, w), r)
        drawRoundRect(Plastic, Offset(0f, c), Size(w, arm), r)
        // Left and right arrows.
        val m = w / 2f
        val a = w * 0.1f
        drawPath(Path().apply { moveTo(w * 0.07f, m); lineTo(w * 0.07f + a * 1.4f, m - a); lineTo(w * 0.07f + a * 1.4f, m + a); close() }, lit)
        drawPath(Path().apply { moveTo(w * 0.93f, m); lineTo(w * 0.93f - a * 1.4f, m - a); lineTo(w * 0.93f - a * 1.4f, m + a); close() }, lit)
    }
}

/** The right stick with a circular arrow around it: "spin the right stick". */
@Composable
fun StickSpinGlyph(size: Dp = 20.dp, arrow: Color = Color.White, modifier: Modifier = Modifier) {
    val turn = 0f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * 0.62f).clip(CircleShape).background(Plastic).background(Shine), contentAlignment = Alignment.Center) {
            Text("R", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.3f).sp, maxLines = 1)
        }
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val sw = w * 0.09f
            val inset = sw / 2f
            rotate(turn) {
                drawArc(arrow, -60f, 270f, false, Offset(inset, inset), Size(w - sw, w - sw), style = Stroke(sw, cap = StrokeCap.Round))
                // Arrow head at the end of the arc (210°).
                val rad = Math.toRadians(210.0)
                val rr = (w - sw) / 2f
                val tip = Offset(w / 2f + rr * kotlin.math.cos(rad).toFloat(), w / 2f + rr * kotlin.math.sin(rad).toFloat())
                val h = w * 0.16f
                drawPath(Path().apply {
                    moveTo(tip.x - h * 0.9f, tip.y + h * 0.2f)
                    lineTo(tip.x + h * 0.2f, tip.y - h * 0.9f)
                    lineTo(tip.x + h * 0.5f, tip.y + h * 0.5f)
                    close()
                }, arrow)
            }
        }
    }
}
