package games.androidports.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.RecentHand
import games.androidports.core.Catalog

/** Opens a game's page from anywhere (set by the app root). */
val LocalOpenGame = compositionLocalOf<(String) -> Unit> { {} }
/** Saves / unsaves a game from anywhere (set by the app root), with the user's saved set. */
val LocalSaved = compositionLocalOf<Pair<Set<String>, (String) -> Unit>> { emptySet<String>() to {} }

/**
 * "Your Recent Hand" at the bottom of the main pages: the ports opened most recently, newest first, with a Clear
 * button. Hidden until something has been opened.
 */
@Composable
fun RecentHandRail(catalog: Catalog, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RecentHand.load(context) }
    val games = remember(catalog, RecentHand.ids.toList()) { RecentHand.ids.mapNotNull(catalog::game) }
    if (games.isEmpty()) return
    val open = LocalOpenGame.current
    val (saved, toggleSaved) = LocalSaved.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardFanIcon(20.dp, Color(0xCCC9A6FF))
            Text("Your Recent Hand", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = LocalAp.current.text.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
            Text(
                "✕ Clear", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Muted,
                modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { RecentHand.clear(context) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        LazyRow(modifier = Modifier.blocksPageSwipes(), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(games, key = { it.id }, contentType = { "card" }) { g ->
                GameCard(
                    game = g,
                    imageUrl = catalog.imageUrl(g.cover),
                    saved = g.id in saved,
                    onToggleSaved = { toggleSaved(g.id) },
                    onClick = { open(g.id) },
                    onFocusChanged = {},
                    modifier = Modifier.width(112.dp),
                )
            }
        }
    }
}

/** Three cards fanned out like a hand, the front one with a diamond pip: the website's Recent Hand mark. */
@Composable
fun CardFanIcon(size: Dp, tint: Color, modifier: Modifier = Modifier) {
    val back = Color(0xFF170C26)
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        val pivot = Offset(12f * k, 20f * k)
        val stroke = Stroke(width = 1.5f * k)
        fun card(top: Float) {
            drawRoundRect(back, Offset(8f * k, top * k), Size(8f * k, 12f * k), CornerRadius(1.5f * k))
            drawRoundRect(tint, Offset(8f * k, top * k), Size(8f * k, 12f * k), CornerRadius(1.5f * k), style = stroke)
        }
        rotate(-24f, pivot) { card(5f) }
        rotate(24f, pivot) { card(5f) }
        card(4f)
        val pip = Path().apply {
            moveTo(12f * k, 7.6f * k); lineTo(13.7f * k, 10f * k); lineTo(12f * k, 12.4f * k); lineTo(10.3f * k, 10f * k); close()
        }
        drawPath(pip, tint)
    }
}
