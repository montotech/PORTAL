package games.androidports.app.ui

import games.androidports.core.isPremium
import games.androidports.app.Potato
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import games.androidports.core.systems

import androidx.compose.ui.graphics.drawscope.rotate

import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import games.androidports.core.Catalog
import games.androidports.core.Game
import games.androidports.core.platformGroups
import games.androidports.core.prettyLabel

val CardShape = RoundedCornerShape(12.dp)

/** Wording matches the website's labels. */
@Composable
fun statusLabel(g: Game): Pair<String, Color>? = when {
    g.flags.delisted -> "Delisted" to Muted
    g.isPremium -> "Premium" to SiteAmber
    g.port.readyToRun == true -> "Ready To Run" to Good
    g.port.readyToRun == false -> "Requires Game Files" to Pink
    else -> null
}

@Composable
fun GradientTitle(text: String, fontSize: TextUnit, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = TextStyle(brush = TitleBrush, fontSize = fontSize, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft)
}

/** Rounded pill used for filters and chips. Selected = high-contrast fill. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, accent: Color? = null) {
    val ap = LocalAp.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused, shape)
            .clip(shape)
            .background(if (selected) (accent ?: ap.pillSelectedBg) else ap.tagBg)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 7.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = if (compact) 13.sp else 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) (if (accent != null) Color.White else ap.pillSelectedFg) else ap.text,
            maxLines = 1,
        )
    }
}

/** Small label; with [onClick] it can be tapped (or picked with a controller), e.g. to filter by it. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        text,
        modifier = modifier.clip(shape).background(TagBg)
            .then(if (onClick != null) Modifier.padFocus(shape).clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun GameCard(
    game: Game,
    imageUrl: String?,
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onClick: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    installed: Boolean = false,
    /** A small line under the title, e.g. "Added 3 days ago" or "1,204 downloads". */
    caption: String? = null,
    /** Lots of downloads this week (Home shows this on at most 4 ports). */
    hot: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            // Each card draws into its own cached layer, so scrolling just moves the picture instead of redrawing the
            // cover, chips and text every frame.
            .graphicsLayer()
            .onFocusChanged { focused = it.isFocused; FocusedGame.note(game.id, it.isFocused); onFocusChanged(it.isFocused) }
            .focusBorder(focused)
            .clip(CardShape)
            .clickable(onClick = onClick)
            .padding(4.dp)
            // Only delisted games get a translucent layer; everything else draws straight through.
            .then(if (game.flags.delisted) Modifier.alpha(0.45f) else Modifier),
    ) {
        Box {
            CoverImage(
                game, imageUrl,
                // (Potato Mode: waits while Home's front Featured picture loads first; see Potato.imagesHeld.)
                model = if (games.androidports.app.Potato.imagesHeld) null else imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            HeartButton(saved, onToggleSaved, Modifier.align(Alignment.TopEnd).padding(3.dp), size = 24.dp)
            if (installed || hot) Column(Modifier.align(Alignment.TopStart).padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (installed) InstalledChip()
                if (hot) HotChip()
            }
            game.compat?.reports?.takeIf { it > 0 }?.let { ReportsPill(it, Modifier.align(Alignment.BottomStart).padding(6.dp)) }
        }
        Text(
            game.name,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // The controller selector already outlines the card, so the title stays as it is.
            modifier = Modifier
                .padding(top = 6.dp)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        // Who made the port.
        game.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)) }
        caption?.let { Text(it, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)) }
        statusLabel(game)?.let { (label, color) -> StatusPill(label, color, Modifier.padding(start = 6.dp, top = 3.dp), slot = "card") }
    }
}

/** Flame-coloured "Hot" tag for the ports getting the most downloads this week. */
@Composable
fun HotChip(modifier: Modifier = Modifier) {
    Text(
        "🔥 HOT", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1,
        // No drop shadow: a shadow on every chip of every card was a real cost while scrolling. A thin dark rim does
        // the same job of keeping it readable on light cover art.
        modifier = modifier.clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Color(0xFFFFB020), Color(0xFFFF4D2E), Color(0xFFE0247A))))
            .border(0.5.dp, Color(0x55000000), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Green "Installed" tag for covers of ports that are on this device. */
@Composable
fun InstalledChip(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xE616A34A)).border(0.5.dp, Color(0x55000000), RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("✓ Installed", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** List-view version of a game card: small cover, details, heart. */
@Composable
fun GameRow(
    game: Game,
    imageUrl: String?,
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onClick: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    installed: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    // The port's Game Files system (the same one the Systems tabs sort by) gives the row its accent colour.
    val system = remember(game) { game.systems().firstOrNull() }
    val accent = system?.let { systemTint(it) } ?: SitePurple
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer()
            .onFocusChanged { focused = it.isFocused; FocusedGame.note(game.id, it.isFocused); onFocusChanged(it.isFocused) }
            .focusBorder(focused)
            .clip(CardShape)
            .background(Brush.horizontalGradient(0f to accent.copy(alpha = 0.16f), 0.45f to CardBg, 1f to CardBg))
            .clickable(onClick = onClick)
            .padding(8.dp)
            // Only delisted games get a translucent layer; everything else draws straight through.
            .then(if (game.flags.delisted) Modifier.alpha(0.45f) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            CoverImage(
                game, imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height(92.dp)
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (installed) InstalledChip(Modifier.align(Alignment.TopStart).padding(4.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(game.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
            game.developer?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                system?.let {
                    Text(
                        systemLabel(it), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(accent, androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.3f))))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                statusLabel(game)?.let { (label, color) -> StatusPill(label, color, slot = "row") }
            }
            // Downloads, when it was added, when it was last updated.
            val facts = remember(game) { rowFacts(game) }
            val dl = game.stats.downloads.toLong()
            if (facts.isNotEmpty() || dl > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                if (dl > 0) {
                    androidx.compose.material3.Icon(ApIcons.Download, contentDescription = null, tint = Muted, modifier = Modifier.size(13.dp))
                    Text(
                        " " + java.text.NumberFormat.getIntegerInstance().format(dl) + if (dl == 1L) " download" else " downloads",
                        fontSize = 11.sp, color = Muted, maxLines = 1,
                    )
                    if (facts.isNotEmpty()) Text("   ", fontSize = 11.sp)
                }
                Text(facts.joinToString("   "), fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HeartButton(saved, onToggleSaved, size = 36.dp, scrim = false)
    }
}

/** Short facts for a list row: when it was added and when it was last updated (downloads are shown with an icon). */
private fun rowFacts(g: Game): List<String> = buildList {
    relativeDay(g.dates.added)?.let { add("＋ Added " + it.replaceFirstChar { c -> c.lowercase() }) }
    relativeDay(g.dates.lastRelease)?.let { add("↻ Updated " + it.replaceFirstChar { c -> c.lowercase() }) }
}

/** Space under the last row (the dock now lives in the top bar). */
/** Room left under scrolling content: small with the dock at the top, enough to clear it when it sits at the bottom. */
val LocalDockClearance = androidx.compose.runtime.staticCompositionLocalOf { 20.dp }
val DockClearance: Dp
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = LocalDockClearance.current

@Composable
fun GameGrid(
    games: List<Game>,
    catalog: Catalog,
    saved: Set<String>,
    state: LazyGridState,
    listView: Boolean,
    onOpen: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    onToggleSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
    minCell: Dp = 120.dp,
    bottomPadding: Dp = DockClearance,
    installed: Set<String> = emptySet(),
    /** Shown full width after the last game (Your Recent Hand on the Games page). */
    footer: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalHaptics.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Controller Up/Down go straight up or down the same column (the default search sometimes jumped to the far end of
    // another row), scrolling a row into view first when it isn't on screen yet.
    val requesters = remember { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
    fun columns() = (state.layoutInfo.visibleItemsInfo.filter { it.key != "footer" }.maxOfOrNull { it.column } ?: 0) + 1
    fun go(from: Int, down: Boolean): Boolean {
        val cols = columns()
        val t = if (down) from + cols else from - cols
        if (t < 0 || t >= games.size) return false
        val r = requesters[t]
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == t }
        if (r != null && visible != null) { runCatching { r.requestFocus() }; return true }
        // Scroll the next row in, and move the highlight onto it as soon as it's on screen (not after the scroll ends).
        val h = info.visibleItemsInfo.firstOrNull { it.index == from }?.size?.height ?: 300
        val scrolling = scope.launch { state.animateScrollBy((if (down) 1 else -1) * (h + 24f)) }
        scope.launch {
            repeat(40) {
                androidx.compose.runtime.withFrameNanos { }
                val r2 = requesters[t]
                if (r2 != null && state.layoutInfo.visibleItemsInfo.any { it.index == t }) {
                    runCatching { r2.requestFocus() }
                    return@launch
                }
                if (!scrolling.isActive) return@repeat
            }
        }
        return true
    }
    // The selector stays inside the grid, never over the search bar and tabs above it.
    RingViewport(modifier.fillMaxWidth()) {
    LazyVerticalGrid(
        columns = if (listView) GridCells.Fixed(1) else GridCells.Adaptive(minCell),
        state = state,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(games.size, key = { games[it].id }, contentType = { if (listView) "row" else "card" }) { i ->
            val g = games[i]
            val url = catalog.imageUrl(g.cover)
            val isSaved = g.id in saved
            val focus: (Boolean) -> Unit = { hasFocus -> if (hasFocus) onFocusedGame(g.id) }
            val req = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.DisposableEffect(i, req) { requesters[i] = req; onDispose { if (requesters[i] === req) requesters.remove(i) } }
            val nav = Modifier.focusRequester(req).onPreviewKeyEvent { e ->
                val dn = e.key == androidx.compose.ui.input.key.Key.DirectionDown
                if (!dn && e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onPreviewKeyEvent false
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                go(i, dn)
            }
            if (listView) GameRow(g, url, isSaved, { onToggleSaved(g.id) }, { onOpen(g.id) }, focus, nav, installed = g.id in installed)
            else GameCard(g, url, isSaved, { onToggleSaved(g.id) }, { onOpen(g.id) }, focus, nav, installed = g.id in installed)
        }
        if (footer != null) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "footer", contentType = "footer") { footer() }
    }
    }
}

/** Link schemes the app opens. Anything else (intent:, file:, content:, javascript: …) is refused. */
private val SAFE_SCHEMES = setOf("https", "http", "obtainium", "market", "mailto")

fun isSafeLink(url: String): Boolean = runCatching { Uri.parse(url.trim()).scheme?.lowercase() in SAFE_SCHEMES }.getOrDefault(false)

fun Context.openUrl(url: String, notFoundMessage: String = "No app can open this link."): Boolean =
    if (!isSafeLink(url)) {
        games.androidports.app.AppLog.w("Link", "Refused to open a link with an unsupported scheme")
        Toast.makeText(this, "This link can't be opened.", Toast.LENGTH_SHORT).show()
        false
    } else try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, notFoundMessage, Toast.LENGTH_SHORT).show()
        false
    }

/** Install instructions are Markdown; show readable plain text until we add a renderer. */
fun plainMarkdown(md: String): String = md
    .replace("**", "").replace("__", "").replace("`", "")
    .lines().joinToString("\n") { line ->
        val t = line.trimStart()
        when {
            t.startsWith("* ") || t.startsWith("- ") -> "• " + t.drop(2)
            else -> line
        }
    }

/** Starts a scrolling list back at the top whenever [key] changes (sort, direction, search or filters), after the new list is laid out. */
@Composable
fun ScrollToTopOnChange(state: androidx.compose.foundation.lazy.grid.LazyGridState, key: Any?) {
    var seen by remember { mutableStateOf(key) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (seen != key) {
            seen = key
            state.scrollToItem(0)
        }
    }
}


/** "Today", "Yesterday", "3 days ago"… from an ISO date or timestamp; null when it can't be read. */
fun relativeDay(iso: String?): String? {
    val d = runCatching { java.time.LocalDate.parse(iso!!.trim().take(10)) }.getOrNull() ?: return null
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now()).toInt()
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "$days days ago"
        days < 14 -> "1 week ago"
        days < 30 -> "${days / 7} weeks ago"
        days < 60 -> "1 month ago"
        days < 365 -> "${days / 30} months ago"
        days < 730 -> "1 year ago"
        else -> "${days / 365} years ago"
    }
}

/** "December 1, 2025" from an ISO date; the original text when it can't be read. */
fun prettyDate(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val d = runCatching { java.time.LocalDate.parse(iso.trim().take(10)) }.getOrNull() ?: return iso
    return d.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " " + d.dayOfMonth + ", " + d.year
}

/** Soft glow behind a device photo (transparent at the edges), instead of a flat grey box. */
fun Modifier.deviceBackdrop(): Modifier =
    background(Brush.radialGradient(listOf(SitePurple.copy(alpha = 0.20f), SitePink.copy(alpha = 0.06f), Color.Transparent)))

/** Inside a Dialog: blur what's behind the window (Android 12+) on top of the usual dim. */
@Composable
fun DialogBlurBehind(radius: Int = 48, dim: Float = 0.45f, grain: Boolean = true) {
    val view = androidx.compose.ui.platform.LocalView.current
    val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    // The window itself never dims or blurs (that blinked, and Android's blur only works on some phones): set before
    // the first frame.
    androidx.compose.runtime.remember(window) {
        window?.setDimAmount(0f)
        window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        true
    }
    if (radius > 0 && !Potato.on) {
        // Snapshot glass behind the popup: the page, frosted, dimmed and grained, fading in (see Glass.kt).
        GlassBehindPopup(dim, grain = grain)
    } else {
        // Just a dim, eased in.
        androidx.compose.runtime.LaunchedEffect(window) {
            val w = window ?: return@LaunchedEffect
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            val start = androidx.compose.runtime.withFrameNanos { it }
            while (true) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val t = ((now - start).toFloat() / 220_000_000L).coerceIn(0f, 1f)
                w.setDimAmount(dim * (1f - (1f - t) * (1f - t)))
                if (t >= 1f) break
            }
        }
    }
}

/** "11/02/2026" from an ISO date. */
fun shortDate(iso: String?): String? {
    val d = runCatching { java.time.LocalDate.parse(iso!!.trim().take(10)) }.getOrNull() ?: return null
    return "%02d/%02d/%04d".format(d.monthValue, d.dayOfMonth, d.year)
}

/** "Today", "Yesterday", "3 days ago", "last week", "2 weeks ago", "last month", "5 months ago", "last year"… */
fun relativePhrase(iso: String?): String? {
    val d = runCatching { java.time.LocalDate.parse(iso!!.trim().take(10)) }.getOrNull() ?: return null
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now()).toInt()
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "$days days ago"
        days < 14 -> "last week"
        days < 30 -> "${days / 7} weeks ago"
        days < 60 -> "last month"
        days < 365 -> "${days / 30} months ago"
        days < 730 -> "last year"
        else -> "${days / 365} years ago"
    }
}

/**
 * Holds back [content] until a page has slid into place (~0.3 s). Used for the lower sections of long detail pages,
 * so opening one doesn't build everything in the same frame the slide starts.
 */
@Composable
fun Deferred(delayMs: Long = 320, immediate: Boolean = false, content: @Composable () -> Unit) {
    var show by remember { mutableStateOf(immediate) }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(delayMs); show = true }
    if (show) content()
}

/** "Oct. 15, 2026" (short month, AP style: May, June and July stay whole). */
fun apDate(iso: String?): String? {
    val d = runCatching { java.time.LocalDate.parse(iso!!.trim().take(10)) }.getOrNull() ?: return null
    val m = listOf("Jan.", "Feb.", "Mar.", "Apr.", "May", "June", "July", "Aug.", "Sept.", "Oct.", "Nov.", "Dec.")[d.monthValue - 1]
    return "$m ${d.dayOfMonth}, ${d.year}"
}

/** "Is this your device?" with the catalog device's picture: Yes links this phone to it everywhere; No stops asking about it. */
@Composable
fun DeviceConfirmCard(h: games.androidports.core.Handheld, imageUrl: String?, onYes: () -> Unit, onNo: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(SitePink.copy(alpha = 0.16f), SitePurple.copy(alpha = 0.14f))))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = imageUrl, contentDescription = h.name, contentScale = ContentScale.Fit,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).deviceBackdrop().padding(3.dp),
        )
        Column(Modifier.weight(1f)) {
            Text("Is this your device?", fontSize = 11.sp, color = Muted)
            Text(h.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Yes", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).padFocus(RoundedCornerShape(50)).clickable(onClick = onYes).padding(horizontal = 12.dp, vertical = 6.dp))
        Text("No", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted,
            modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable(onClick = onNo).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** The "Featured" heading used above featured blocks: a gradient sparkle, gradient title and a short fading underline. */
@Composable
fun FeaturedTitle(text: String = "Featured", modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            RocketIcon(17.dp)
            Text(text.uppercase(), style = TextStyle(brush = TitleBrush, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp))
        }
        Box(
            Modifier.width(72.dp).height(2.dp).clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(SitePink, SitePurple.copy(alpha = 0f)))),
        )
    }
}

/** A small rocket in the title gradient, for the Featured heading. Drawn so it needs no extra icon set. */
@Composable
fun RocketIcon(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * k, y * k)
        // Tilted 45°, nose to the top right, like it's taking off.
        rotate(45f) {
            val body = androidx.compose.ui.graphics.Path().apply {
                moveTo(12f * k, 1.5f * k)
                cubicTo(15.5f * k, 4f * k, 16.5f * k, 8.5f * k, 16f * k, 15f * k)
                lineTo(8f * k, 15f * k)
                cubicTo(7.5f * k, 8.5f * k, 8.5f * k, 4f * k, 12f * k, 1.5f * k)
                close()
                // Fins.
                moveTo(8.3f * k, 10.5f * k); lineTo(5f * k, 14.5f * k); lineTo(5f * k, 18f * k); lineTo(8.2f * k, 15.6f * k); close()
                moveTo(15.7f * k, 10.5f * k); lineTo(19f * k, 14.5f * k); lineTo(19f * k, 18f * k); lineTo(15.8f * k, 15.6f * k); close()
            }
            drawPath(body, TitleBrush)
            // Window.
            drawCircle(Color(0xFF14101F), radius = 1.7f * k, center = p(12f, 8.5f))
            // Flame.
            val flame = androidx.compose.ui.graphics.Path().apply {
                moveTo(9.8f * k, 16.3f * k); lineTo(14.2f * k, 16.3f * k); lineTo(12f * k, 22.5f * k); close()
            }
            drawPath(flame, Brush.verticalGradient(listOf(Color(0xFFFFB020), Color(0xFFFF4D2E)), startY = 16f * k, endY = 22.5f * k))
        }
    }
}

/**
 * The game whose card holds the controller highlight right now (null when the highlight is on anything else), so the
 * controller's Save button works on any game card and its hint only shows when there's a game to save.
 */
object FocusedGame {
    var id by mutableStateOf<String?>(null)
        private set
    fun note(gameId: String, focused: Boolean) {
        if (focused) id = gameId else if (id == gameId) id = null
    }
}

/** The original game's title, without the port's name: "Hollow Knight: Silksong (SilksongAndroid-Achievements)" → "Hollow Knight: Silksong". */
fun originalTitle(name: String): String = name.replace(Regex("""\s*\([^()]*\)\s*$"""), "").ifBlank { name }

/**
 * A game's cover, or (when it has none yet, e.g. a port added minutes ago whose picture is still being copied over)
 * [CoverPlaceholder] in its place, the same size and shape. [model] is what's loaded (Potato Mode can hold it back).
 */
@Composable
fun CoverImage(
    game: Game?,
    url: String?,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    model: Any? = url,
) {
    if (url == null && game != null) CoverPlaceholder(game, modifier)
    else AsyncImage(model = model, contentDescription = contentDescription, contentScale = contentScale, modifier = modifier)
}

/**
 * A stand-in cover: the original game's title on a deep plum gradient (the same for every system). Drawn in one pass with no image,
 * no extra layouts and nothing loaded, so a screen full of them costs about the same as plain cards. The text is sized
 * to the cover (and left out on covers too small to read it).
 */
@Composable
fun CoverPlaceholder(game: Game, modifier: Modifier = Modifier) {
    val title = remember(game.name) { originalTitle(game.name) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 2)
    Box(
        modifier
            .semantics { this.contentDescription = title }
            .drawWithCache {
                // The same for every system: a deep plum, PORTAL's purple dimmed, fading to near-black.
                val bg = Brush.linearGradient(
                    listOf(Color(0xFF2B2140), Color(0xFF120E1A)),
                    start = androidx.compose.ui.geometry.Offset(0f, 0f),
                    end = androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height),
                )
                val sheen = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.06f), 0.5f to Color.Transparent,
                    start = androidx.compose.ui.geometry.Offset(0f, 0f), end = androidx.compose.ui.geometry.Offset(size.width, size.height * 0.6f),
                )
                val pad = size.width * 0.11f
                val text = if (size.width < 40.dp.toPx()) null else {
                    val px = (size.width / 7.5f).coerceIn(9.dp.toPx(), 26.dp.toPx())
                    measurer.measure(
                        androidx.compose.ui.text.AnnotatedString(title),
                        style = androidx.compose.ui.text.TextStyle(
                            color = Color.White, fontSize = px.toSp(), lineHeight = (px * 1.12f).toSp(),
                            fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        ),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 5,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (size.width - 2 * pad).toInt().coerceAtLeast(1)),
                    )
                }
                val accent = size.height * 0.025f
                val spine = Brush.horizontalGradient(listOf(SitePink.copy(alpha = 0.7f), SitePurple.copy(alpha = 0.7f)))
                onDrawBehind {
                    drawRect(bg)
                    drawRect(sheen)
                    // A thin bar in the app's pink-to-purple along the top, like a case spine.
                    drawRect(spine, size = androidx.compose.ui.geometry.Size(size.width, accent))
                    text?.let { t ->
                        drawText(t, topLeft = androidx.compose.ui.geometry.Offset((size.width - t.size.width) / 2f, (size.height - t.size.height) / 2f))
                    }
                }
            },
    )
}
