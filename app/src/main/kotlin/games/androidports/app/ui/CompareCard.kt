package games.androidports.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.core.Catalog
import games.androidports.core.Game

private class CmpRow(
    val group: String,
    val label: String,
    val a: String?,
    val b: String?,
    val bestSide: Int = -1,
    /** Colour for the better side (green unless set), and optionally for the worse side. */
    val bestColor: Color? = null,
    val worseColor: Color? = null,
    /** Values shown green whichever side they're on (Dual screen: "Yes", "Yes with mod"). */
    val greenIf: ((String) -> Boolean)? = null,
) {
    val differs get() = (a ?: "") != (b ?: "")
}

private fun money(g: Game) = if (g.pricing.isFree) "Free" else "$" + "%.2f".format(g.pricing.price)

private fun buildRows(a: Game, b: Game): List<CmpRow> {
    fun both(group: String, label: String, f: (Game) -> String?) = CmpRow(group, label, f(a)?.takeIf { it.isNotBlank() }, f(b)?.takeIf { it.isNotBlank() })
    val ua = a.dates.lastRelease.orEmpty().take(10)
    val ub = b.dates.lastRelease.orEmpty().take(10)
    val newer = if (ua.isNotEmpty() && ub.isNotEmpty() && ua != ub) (if (ua > ub) 0 else 1) else -1
    fun updated(g: Game) = g.dates.lastRelease?.takeIf { it.isNotBlank() }?.let { iso -> (shortDate(iso) ?: iso) + (relativePhrase(iso)?.let { " ($it)" } ?: "") }
    fun bigger(x: Double?, y: Double?) = if (x != null && y != null && x != y) (if (x > y) 0 else 1) else -1
    val starsA = a.stats.githubStars?.takeIf { it > 0 }
    val starsB = b.stats.githubStars?.takeIf { it > 0 }
    val dlA = a.stats.downloads.takeIf { it > 0 }
    val dlB = b.stats.downloads.takeIf { it > 0 }
    fun score(g: Game) = g.stats.communityScore?.takeIf { it > 0 && g.stats.reviewCount > 0 }
    fun rating(g: Game) = score(g)?.let { "★ %.1f (%d)".format(it, g.stats.reviewCount.toInt()) }
    val repA = a.compat?.reports?.takeIf { it > 0 }
    val repB = b.compat?.reports?.takeIf { it > 0 }
    val fmt = java.text.NumberFormat.getIntegerInstance()
    return listOf(
        both("Port", "Port developer") { it.developer },
        CmpRow("Port", "Last updated", updated(a), updated(b), newer),
        both("Port", "Added to site") { relativePhrase(it.dates.added) },
        both("Port", "Type") { it.port.type },
        both("Port", "Method") { it.port.methods.joinToString(", ") },
        both("Port", "Source") { it.port.source },
        both("Port", "Price") { money(it) },
        both("Technical", "Game files") { g -> when (g.port.readyToRun) { true -> "Ready To Run"; false -> "Requires Game Files"; null -> null } },
        both("Technical", "Open source") { g -> g.port.openSource?.let { if (it) "Yes" else "No" } },
        both("Technical", "Controller support") { it.port.controllerSupport.joinToString(", ") },
        both("Technical", "Dual screen") { it.port.dualScreen }.let { r ->
            CmpRow(r.group, r.label, r.a, r.b, greenIf = { v -> v.trim().startsWith("yes", ignoreCase = true) })
        },
        both("Technical", "Minimum Android version") { g -> g.port.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }?.let { "Android $it" } },
        CmpRow("Technical", "GitHub stars", starsA?.let { fmt.format(it.toLong()) }, starsB?.let { fmt.format(it.toLong()) }, bigger(starsA, starsB)),
        // Rating: yellow for the higher one, orange for the lower; only when both have a rating.
        CmpRow("Community", "Rating", rating(a), rating(b), bigger(score(a), score(b)), Color(0xFFFACC15), Color(0xFFFB923C)),
        CmpRow("Community", "Compatibility reports", repA?.toString(), repB?.toString(), bigger((repA ?: 0).toDouble(), (repB ?: 0).toDouble())),
        CmpRow("Community", "Downloads", dlA?.let { fmt.format(it.toLong()) }, dlB?.let { fmt.format(it.toLong()) }, bigger(dlA, dlB)),
        both("Details", "Tags") { it.badges.joinToString(", ") },
    ).filter { it.a != null || it.b != null }
}

/** Other ports of the same game (same IGDB id), compared two at a time, showing only what differs. */
/** Every port of the same game (same IGDB id), this one first, then newest release first. Just [game] if there are none. */
internal fun portVersions(game: Game, catalog: Catalog): List<Game> {
    val igdb = game.igdbId?.trim().orEmpty()
    if (igdb.isEmpty()) return listOf(game)
    return catalog.games.filter { it.igdbId?.trim() == igdb && (!it.flags.delisted || it.id == game.id) }
        .sortedByDescending { it.dates.lastRelease.orEmpty() }
        .let { l -> l.firstOrNull { it.id == game.id }?.let { cur -> listOf(cur) + l.filter { it.id != game.id } } ?: l }
}

/** Names for a set of versions: the developer, with the method added when two ports share a developer. */
internal fun versionNames(group: List<Game>): List<String> =
    group.map { g -> g.developer ?: g.name }.let { base ->
        group.mapIndexed { i, g -> if (base.count { it == base[i] } > 1) base[i] + (g.port.methods.firstOrNull()?.let { " ($it)" } ?: " #${i + 1}") else base[i] }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareCard(game: Game, catalog: Catalog, onOpenGame: (String) -> Unit) {
    val group = remember(game.id, catalog) { portVersions(game, catalog) }
    if (group.size < 2) return

    val names = remember(group) { versionNames(group) }
    var pickA by remember(game.id) { mutableStateOf(group[0].id) }
    var pickB by remember(game.id) { mutableStateOf(group[1].id) }
    var showSame by remember(game.id) { mutableStateOf(false) }
    val a = group.first { it.id == pickA }
    val b = group.firstOrNull { it.id == pickB } ?: group[1]
    // Left and right follow the "N PORTS OF THIS GAME" toggle at the top (alphabetical by developer), so each port
    // stays on the same side in both places.
    val sideOrder = remember(group) { group.sortedBy { (it.developer ?: it.name).lowercase() }.map { it.id } }
    val (left, right) = if (sideOrder.indexOf(a.id) <= sideOrder.indexOf(b.id)) a to b else b to a
    val rows = remember(left.id, right.id) { buildRows(left, right) }
    val diff = rows.filter { it.differs }
    val same = rows.filter { !it.differs }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("COMPARE PORTS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft)

        if (group.size > 2) {
            listOf("Compare" to true, "With" to false).forEach { (title, isA) ->
                Text(title.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEachIndexed { i, g ->
                        Pill(names[i], (if (isA) pickA else pickB) == g.id, { if (isA) pickA = g.id else pickB = g.id }, compact = true)
                    }
                }
            }
        }

        // Column headers: the two ports, tappable.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(left, right).forEach { g ->
                // The port you're looking at is marked: gradient outline, tinted fill and a "Viewing" tag. It doesn't
                // link anywhere (you're already here); the other one opens its page.
                val here = g.id == game.id
                val shape = RoundedCornerShape(10.dp)
                Column(
                    Modifier.weight(1f).clip(shape)
                        .background(if (here) androidx.compose.ui.graphics.Brush.linearGradient(listOf(SitePink.copy(alpha = 0.22f), SitePurple.copy(alpha = 0.22f))) else androidx.compose.ui.graphics.SolidColor(LocalAp.current.tagBg))
                        .then(if (here) Modifier.border(1.5.dp, ButtonBrush, shape) else Modifier)
                        .then(if (here) Modifier else Modifier.padFocus(shape).clickable { onOpenGame(g.id) })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(names[group.indexOfFirst { it.id == g.id }] + if (here) "" else " ↗", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2)
                }
            }
        }

        if (diff.isEmpty()) {
            Text("These ports are identical.", color = Muted, fontSize = 13.sp)
        } else {
            diff.groupBy { it.group }.forEach { (name, list) ->
                Text(name.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                list.forEach { CompareRow(it) }
            }
        }
        if (same.isNotEmpty() && diff.isNotEmpty()) {
            Text(
                if (showSame) "Hide matching rows" else "Show ${same.size} matching row${if (same.size == 1) "" else "s"}",
                color = AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padFocus(RoundedCornerShape(10.dp)).clickable { showSame = !showSame },
            )
            AnimatedVisibility(showSame) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { same.forEach { CompareRow(it) } }
            }
        }
    }
}

@Composable
private fun CompareRow(r: CmpRow) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(r.label, fontSize = 12.sp, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(r.a to 0, r.b to 1).forEach { (v, side) ->
                val best = r.bestSide == side
                val worse = r.bestSide >= 0 && r.bestSide != side && r.worseColor != null
                val tone: Color? = when {
                    v != null && r.greenIf?.invoke(v) == true -> Good
                    best -> r.bestColor ?: Good
                    worse -> r.worseColor
                    else -> null
                }
                Text(
                    v ?: "—",
                    modifier = Modifier.weight(1f)
                        .then(if (r.differs) Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, tone ?: LocalAp.current.outline, RoundedCornerShape(8.dp)).padding(8.dp) else Modifier.padding(horizontal = 2.dp)),
                    fontSize = 13.sp, color = tone ?: Color.Unspecified, fontWeight = if (tone != null) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
