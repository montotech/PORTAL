package games.androidports.app.ui

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.clickable

import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.foundation.layout.width

import androidx.compose.foundation.background
import androidx.compose.foundation.border

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.App
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import games.androidports.core.Game
import kotlinx.coroutines.launch

internal val StarGold = Color(0xFFFCC04D)
private val StarPreview = Color(0xFFFFD66B)
private val StarEmpty = Color(0x40CBC3DA)

/** Ratings given from this device: one per port, like the website (which keeps them per browser). */
private object MyRatings {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("star_ratings", android.content.Context.MODE_PRIVATE)
    fun get(c: android.content.Context, gameId: String): Double? = prefs(c).getFloat(gameId, 0f).takeIf { it > 0f }?.toDouble()
    fun id(c: android.content.Context, gameId: String): String? = prefs(c).getString("$gameId.id", null)
    fun put(c: android.content.Context, gameId: String, rating: Double, recordId: String?) {
        val e = prefs(c).edit()
        e.putFloat(gameId, rating.toFloat())
        if (recordId != null) e.putString("$gameId.id", recordId)
        e.apply()
    }
    fun remove(c: android.content.Context, gameId: String) {
        prefs(c).edit().remove(gameId).remove("$gameId.id").apply()
    }
}

private val RatingWords = mapOf(0.5 to "Awful", 1.0 to "Bad", 1.5 to "Poor", 2.0 to "Meh", 2.5 to "Okay", 3.0 to "Decent", 3.5 to "Good", 4.0 to "Great", 4.5 to "Excellent", 5.0 to "Masterpiece")
private fun starsText(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/** Five stars filled to [value] (0–5, any fraction). */
@Composable
internal fun Stars(value: Double, size: androidx.compose.ui.unit.Dp, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(size / 12)) {
        for (i in 1..5) {
            val fill = ((value - (i - 1)).coerceIn(0.0, 1.0)).toFloat()
            Box(Modifier.size(size)) {
                Icon(Icons.Filled.Star, null, tint = StarEmpty, modifier = Modifier.size(size))
                Box(Modifier.fillMaxHeight().fillMaxWidth(fill).clipToBounds()) {
                    Icon(Icons.Filled.Star, null, tint = color, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).size(size))
                }
            }
        }
    }
}

/** Your rating for a port, kept on this device and sent to the site. Shared by the header tile and the rating popup. */
class MyRating internal constructor(
    private val context: android.content.Context,
    private val gameId: String,
    private val client: games.androidports.app.SubmissionClient,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val haptics: games.androidports.app.Haptics?,
) {
    var mine by mutableStateOf(MyRatings.get(context, gameId))
        private set
    var busy by mutableStateOf(false)
        private set
    var note by mutableStateOf<String?>(null)

    fun submit(v: Double) {
        if (busy || v == mine) return
        busy = true
        note = "Saving…"
        haptics?.perform(Haptic.Select)
        val id = MyRatings.id(context, gameId)
        scope.launch {
            val result = if (mine != null && id != null) client.updateRating(gameId, id, v).map { id } else client.sendRating(gameId, v)
            result
                .onSuccess { newId -> MyRatings.put(context, gameId, v, newId); val first = mine == null; mine = v; note = if (first) "Thanks for rating!" else "Rating updated." }
                .onFailure { e -> note = e.message ?: "Couldn't send your rating." }
            busy = false
        }
    }

    fun clear() {
        val id = MyRatings.id(context, gameId)
        if (busy || mine == null) return
        busy = true
        note = "Removing…"
        scope.launch {
            val result = if (id != null) client.removeRating(gameId, id) else Result.success(Unit)
            result
                .onSuccess { MyRatings.remove(context, gameId); mine = null; note = "Rating removed." }
                .onFailure { e -> note = e.message ?: "Couldn't remove your rating." }
            busy = false
        }
    }
}

@Composable
fun rememberMyRating(game: Game): MyRating {
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { (context.applicationContext as App).submissions }
    return remember(game.id) { MyRating(context, game.id, client, scope, haptics) }
}

/**
 * The rating popup: the community average, then big stars you tap or slide across (half stars), or move with the D-pad
 * and press A. Letting go saves it; you can change it any time, or remove it.
 */
@Composable
fun RatingDialog(game: Game, rating: MyRating, onDismiss: () -> Unit) {
    val haptics = LocalHaptics.current
    val ap = LocalAp.current
    var preview by remember(game.id) { mutableStateOf<Double?>(null) }
    val count = game.stats.reviewCount.toInt()
    val average = game.stats.communityRating?.takeIf { count > 0 && it > 0 }
    val starsFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { rating.note = null; kotlinx.coroutines.delay(60); runCatching { starsFocus.requestFocus() } }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        DialogBlurBehind(24, 0.5f)
        FocusRingHost {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ap.sheetBg)
                    .border(1.dp, ap.outline, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("RATE THIS PORT", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft)
                Text(game.name, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (average != null) {
                        Stars(average, 12.dp, StarGold)
                        Text("%.1f".format(average), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("· $count ${if (count == 1) "rating" else "ratings"}", fontSize = 12.sp, color = Muted)
                    } else Text("No community ratings yet", fontSize = 12.sp, color = Muted)
                }

                // Your stars: tap, or press and slide; letting go saves.
                val shown = preview ?: rating.mine ?: 0.0
                Stars(
                    shown, 40.dp, if (preview != null) StarPreview else StarGold,
                    Modifier
                        .padding(top = 4.dp)
                        .focusRequester(starsFocus)
                        .padFocus(RoundedCornerShape(12.dp))
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft -> { preview = ((preview ?: rating.mine ?: 3.0) - 0.5).coerceAtLeast(0.5); haptics?.perform(Haptic.Tick); true }
                                Key.DirectionRight -> { preview = ((preview ?: rating.mine ?: 2.5) + 0.5).coerceAtMost(5.0); haptics?.perform(Haptic.Tick); true }
                                Key.ButtonA, Key.Enter, Key.DirectionCenter -> { preview?.let { rating.submit(it); preview = null; true } ?: false }
                                else -> false
                            }
                        }
                        .onFocusChanged { if (!it.isFocused) preview = null }
                        .focusable()
                        .pointerInput(game.id) {
                            // Each star is split in two: its left half is a half star.
                            val starW = size.width / 5f
                            fun at(x: Float) = (kotlin.math.ceil((x / starW * 2f).coerceIn(0.01f, 9.99f).toDouble()) / 2.0).coerceIn(0.5, 5.0)
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                preview = at(down.position.x)
                                haptics?.perform(Haptic.Tick)
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { preview?.let { rating.submit(it) }; break }
                                    val v = at(ch.position.x)
                                    if (v != preview) { preview = v; haptics?.perform(Haptic.Tick) }
                                    ch.consume()
                                }
                                preview = null
                            }
                        },
                )
                // The pick being made, or yours, or what just happened.
                val p = preview
                val m = rating.mine
                Text(
                    when {
                        p != null -> "${starsText(p)} ★  ${RatingWords[p].orEmpty()}"
                        rating.note != null -> rating.note!!
                        m != null -> "You rated it ${starsText(m)} ★  ${RatingWords[m].orEmpty()}"
                        else -> "Tap or slide across the stars"
                    },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (p != null) StarPreview else Muted,
                )

                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (m != null) {
                        Text(
                            "Remove rating", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentSoft,
                            modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, ap.outline, RoundedCornerShape(50))
                                .padFocus(RoundedCornerShape(50)).clickable(enabled = !rating.busy) { rating.clear() }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                    GradientButton("Done", onDismiss, height = 40.dp)
                }
            }
        }
    }
}

