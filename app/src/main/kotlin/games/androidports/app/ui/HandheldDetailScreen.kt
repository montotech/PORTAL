package games.androidports.app.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.graphics.Brush

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.ui.graphics.toArgb

import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import games.androidports.core.functionality
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.core.Catalog
import games.androidports.core.FUNC_COOLING
import games.androidports.core.FUNC_DUAL
import games.androidports.core.FUNC_VIDEO
import games.androidports.core.Handheld
import games.androidports.core.HandheldFilter
import games.androidports.core.ratingRank
import games.androidports.core.performanceLowToHigh
import games.androidports.core.reportsForDevice
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.launch

private const val AFFILIATE_DISCLOSURE = "https://www.androidports.games/affiliate-disclosure"

/** One tappable spec: shows [text] and, when tapped, opens the Devices tab with [apply] on the filter. */
private class Spec(val text: String, val apply: ((HandheldFilter) -> HandheldFilter)?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandheldDetailScreen(
    handheld: Handheld,
    catalog: Catalog,
    onOpenGame: (String) -> Unit,
    onFilterDevices: (((HandheldFilter) -> HandheldFilter)) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val h = handheld

    // Every picture of the device; tapping the main one opens them full screen.
    val pictures = remember(h) { (listOfNotNull(h.hero) + h.images).distinct() }
    var viewerAt by remember { mutableStateOf<Int?>(null) }
    val image: @Composable (Modifier) -> Unit = { m ->
        Box(
            m.aspectRatio(4f / 3f).clip(CardShape).background(Color.Transparent).deviceBackdrop()
                .padFocus(CardShape).clickable(enabled = pictures.isNotEmpty()) { viewerAt = 0 },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = catalog.imageUrl(h.hero ?: h.images.firstOrNull()),
                contentDescription = h.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(10.dp),
            )
            if (pictures.size > 1) {
                Text(
                    "1 / ${pictures.size}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(50))
                        .background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
    viewerAt?.let { start -> ImageViewer(pictures, start, catalog, h.name) { viewerAt = null } }

    val info: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            h.company?.let { Text(it.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Magenta) }
            Text(h.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            h.chipsets.firstOrNull()?.name?.let { Text(it, color = Muted) }
            PerformanceScale(h, catalog)
            val tags = listOfNotNull(h.size, h.formFactor, h.status)
            if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.take(3).forEach { Tag(it) }
            }
            h.price?.let { Text(priceText(it), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            StoreButtons(h, onOpen = { context.openUrl(it) })
        }
    }

    // The reports badge near the top scrolls down to the Compatibility card.
    val pageScroll = rememberScrollState()
    val pageScope = androidx.compose.runtime.rememberCoroutineScope()
    val viewportTop = remember { floatArrayOf(0f) }
    val compatTop = remember { floatArrayOf(-1f) }
    val compatFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val padHere = LocalGamepadConnected.current
    val pageDensity = androidx.compose.ui.platform.LocalDensity.current
    val ownReports = remember(h, catalog) { catalog.reportsForDevice(h).filter { catalog.game(it.gameId) != null } }
    Column(
        modifier.fillMaxSize()
            .onGloballyPositioned { viewportTop[0] = it.positionInRoot().y }
            .verticalScroll(pageScroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (compact) {
            image(Modifier.fillMaxWidth())
            info()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                image(Modifier.width(300.dp))
                Column(Modifier.weight(1f)) { info() }
            }
        }
        if (ownReports.isNotEmpty()) {
            DeviceReportsBadge(ownReports) {
                pageScope.launch {
                    if (compatTop[0] < 0f) kotlinx.coroutines.delay(360) // the lower cards appear just after the page opens
                    if (compatTop[0] >= 0f) {
                        val margin = with(pageDensity) { 72.dp.toPx() }
                        pageScroll.animateScrollTo((compatTop[0] - viewportTop[0] - margin).toInt().coerceIn(0, pageScroll.maxValue))
                    }
                    // With a controller, the highlight goes down there too (instead of staying up on the badge).
                    if (padHere) runCatching { compatFocus.requestFocus() }
                }
            }
        }

        h.coupons.forEach { c ->
            Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(12.dp)) {
                Text(listOfNotNull(c.amount?.let { "$it off" }, c.store).joinToString(" · ").ifBlank { c.name ?: "Coupon" }, fontWeight = FontWeight.SemiBold, color = Good)
                c.code?.let { Text("Code: $it", fontSize = 14.sp) }
                c.expires?.let { Text("Expires $it", fontSize = 12.sp, color = Muted) }
            }
        }

        // ---- Specs: grouped cards. Highlighted values are tappable and open the Devices tab filtered by them.
        fun one(text: String, apply: (HandheldFilter) -> HandheldFilter) = listOf(Spec(text, apply))
        val hardware = buildList<Pair<String, List<Spec>>> {
            h.company?.let { c -> add("Brand" to one(c) { it.copy(brands = setOf(c)) }) }
            h.chipsets.mapNotNull { it.name }.takeIf { it.isNotEmpty() }?.let { names ->
                add("Chipset" to names.map { n -> Spec(n) { it.copy(chipsets = setOf(n)) } })
            }
            h.chipsets.mapNotNull { it.manufacturer }.distinct().takeIf { it.isNotEmpty() }?.let { ms ->
                add("Chip Maker" to ms.map { m -> Spec(m) { it.copy(chipMakers = setOf(m)) } })
            }
            h.performance?.let { p -> add("Performance" to one(p) { it.copy(performance = setOf(p)) }) }
            h.ram.takeIf { it.isNotEmpty() }?.let { rs -> add("RAM" to rs.map { r -> Spec(r) { it.copy(ram = setOf(r)) } }) }
        }
        val design = buildList<Pair<String, List<Spec>>> {
            h.type?.let { t -> add("Type" to one(t) { it.copy(types = setOf(t)) }) }
            h.formFactor?.let { f -> add("Form Factor" to one(f) { it.copy(formFactors = setOf(f)) }) }
            h.size?.let { s -> add("Screen Size" to one(s) { it.copy(sizes = setOf(s)) }) }
            h.priceTier?.let { p -> add("Price Range" to one(p) { it.copy(priceTiers = setOf(p)) }) }
        }
        val more = buildList<Pair<String, List<Spec>>> {
            h.androidVersions.takeIf { it.isNotEmpty() }?.let { add("Android" to it.map { v -> Spec(v, null) }) }
            prettyDate(h.released)?.let { add("Released" to listOf(Spec(it, null))) }
        }
        val functions = listOf(
            Triple("Active Cooling", h.activeCooling == true, FUNC_COOLING),
            Triple("Video Out", h.videoOut == true, FUNC_VIDEO),
            Triple("Dual Screen", FUNC_DUAL in h.functionality(), FUNC_DUAL),
        )
        SpecGroup("Hardware", SiteBlue, hardware, onFilterDevices)
        SpecGroup("Design", SitePink, design, onFilterDevices)
        Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FUNCTIONALITY", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = SiteGreen)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                functions.forEach { (label, yes, key) ->
                    val tint = if (yes) SiteGreen else Muted
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(tint.copy(alpha = if (yes) 0.14f else 0.08f))
                            .padFocus(RoundedCornerShape(12.dp)).clickable(enabled = yes) { onFilterDevices { f -> f.copy(functionality = setOf(key)) } }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                            Text(if (yes) "✓" else "✕", color = tint, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = if (yes) Color.Unspecified else Muted)
                    }
                }
            }
        }
        if (h.features.isNotEmpty()) {
            SpecGroup("Features", SitePurple, listOf("" to h.features.map { f -> Spec(f) { it.copy(features = setOf(f)) } }), onFilterDevices)
        }
        if (h.controls.isNotEmpty()) {
            SpecGroup("Controls", SiteCyan, listOf("" to h.controls.map { c -> Spec(c) { it.copy(controls = setOf(c)) } }), onFilterDevices)
        }
        SpecGroup("More", Muted, more, onFilterDevices)

        Deferred {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---- Compatibility: how each game performed on this device.
        // Reports from other devices with the same processor, offered behind the Similar Specs toggle.
        val chipNames = remember(h) { h.chipsets.mapNotNull { it.name?.let(::chipKey) }.filter { it.isNotBlank() }.toSet() }
        val chipIds = remember(h) { h.chipsets.map { it.id }.toSet() }
        val own = remember(h, catalog) { catalog.reportsForDevice(h) }
        val similar = remember(h, catalog) {
            if (chipNames.isEmpty() && chipIds.isEmpty()) emptyList() else {
                val ownIds = own.map { it.id }.toSet()
                catalog.reports.filter { r ->
                    if (r.id in ownIds) return@filter false
                    val other = r.deviceId?.let { catalog.handheld(it) }
                    if (other?.id == h.id) return@filter false
                    val sameChip = other?.chipsets?.any { it.id in chipIds || it.name?.let(::chipKey)?.let { k -> k in chipNames } == true } == true
                    sameChip || (r.processor?.let(::chipKey)?.let { p -> p.isNotBlank() && chipNames.any { it == p } } == true)
                }
            }
        }
        // No reports of its own? Start with reports from devices with the same processor, clearly labelled.
        var withSimilar by rememberSaveable(h.id) { mutableStateOf(own.isEmpty() && similar.isNotEmpty()) }
        // Every report as its own row (like a game page's Compatibility card): the game, how it ran, the tester's specs
        // and notes. Newest first; similar-device reports are marked as such.
        val rows = remember(own, similar, withSimilar) {
            val ownRows = own.map { it to false }
            val simRows = if (withSimilar) similar.map { it to true } else emptyList()
            (ownRows + simRows).filter { catalog.game(it.first.gameId) != null }
                // Newest first, always (reports with no date go last).
                .sortedWith(compareByDescending<Pair<games.androidports.core.Report, Boolean>> { it.first.submitted.orEmpty() }.thenBy { catalog.game(it.first.gameId)?.name?.lowercase() ?: "" })
        }
        Column(
            Modifier.fillMaxWidth()
                .onGloballyPositioned { compatTop[0] = it.positionInRoot().y + pageScroll.value.toFloat() }
                // Asking this section for focus puts the highlight on its first item.
                .focusRequester(compatFocus).focusGroup()
                .clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("COMPATIBILITY", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft, modifier = Modifier.weight(1f))
                if (similar.isNotEmpty()) Pill("Similar Specs", withSimilar, { withSimilar = !withSimilar }, compact = true)
            }
            if (own.isNotEmpty()) {
                val average = remember(own) {
                    val ranks = own.map { ratingRank(it.rating) }.filter { it >= 0 }
                    if (ranks.isEmpty()) null else RATINGS[Math.round(ranks.average()).toInt().coerceIn(0, RATINGS.lastIndex)]
                }
                val gameCount = own.map { it.gameId }.distinct().size
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    average?.let { RatingChip(it, solid = true) }
                    Text(
                        (if (own.size == 1) "" else "on average · ") + "${own.size} report${if (own.size == 1) "" else "s"} · $gameCount game${if (gameCount == 1) "" else "s"}",
                        fontSize = 13.sp, color = Muted,
                    )
                }
            } else {
                Text("No reports from this exact device yet.", fontSize = 13.sp, color = Muted)
            }
            // The note can be closed with its ×; it then stays hidden on every device page.
            val notePrefs = remember { context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE) }
            var noteHidden by remember { mutableStateOf(notePrefs.getBoolean("similar_note_hidden", false)) }
            if (withSimilar && similar.isNotEmpty() && !noteHidden) {
                val chip = h.chipsets.firstOrNull()?.name
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x332D7FF9)).padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(ApIcons.Chip, null, tint = SiteBlue, modifier = Modifier.size(16.dp))
                    Text(
                        "Showing ${similar.size} report${if (similar.size == 1) "" else "s"} from other devices" +
                            (chip?.let { " with the $it" } ?: " with the same processor") + ". They're marked “Similar device”.",
                        fontSize = 12.sp, color = SiteBlue, modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.align(Alignment.Top).size(26.dp).clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
                            .clickable { noteHidden = true; notePrefs.edit().putBoolean("similar_note_hidden", true).apply() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Hide this note", tint = Muted, modifier = Modifier.size(15.dp)) }
                }
            }
            if (rows.isNotEmpty()) {
                var shownCount by rememberSaveable(h.id) { mutableStateOf(6) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.take(shownCount).forEach { (r, isSimilar) -> DeviceReportRow(r, isSimilar, catalog, onOpenGame) }
                }
                if (rows.size > shownCount) Pill("Show more (${rows.size - shownCount} left)", false, { shownCount += 10 }, compact = true)
                else if (shownCount > 6) Pill("Show fewer", false, { shownCount = 6 }, compact = true)
            }
        }

        h.notes?.let {
            SectionTitle("Notes")
            MarkdownText(it)
        }
        }
        }
        // Keep the last section clear of the system navigation bar.
        // Room for the bottom dock, so the end of the page (Compatibility) isn't hidden behind it.
        androidx.compose.foundation.layout.Spacer(Modifier.navigationBarsPadding().height(DockClearance + 24.dp))
    }
}

/** "Buy (Affiliate)" + "Store page" side by side, with the disclosure under the affiliate button. */
@Composable
private fun StoreButtons(h: Handheld, onOpen: (String) -> Unit) {
    val affiliate = h.links.affiliate
    val store = h.links.store
    if (affiliate == null && store == null) return
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(8.dp)
            if (affiliate != null) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(shape).background(BuyBrush).padFocus(shape).clickable { onOpen(affiliate) },
                    contentAlignment = Alignment.Center,
                ) { Text("Buy (Affiliate)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
            }
            if (store != null) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(shape)
                        .background(CardBg)
                        .padFocus(shape).clickable { onOpen(store) },
                    contentAlignment = Alignment.Center,
                ) { Text("Store page ↗", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1) }
            }
        }
        if (affiliate != null) {
            val text = buildAnnotatedString {
                append("Affiliate link: we may earn a commission at no extra cost to you. ")
                pushStringAnnotation("URL", AFFILIATE_DISCLOSURE)
                withStyle(SpanStyle(color = AccentSoft, textDecoration = TextDecoration.Underline)) { append("Learn more") }
                pop()
            }
            // ClickableText is touch-only: it never takes controller focus, so D-pad navigation skips the link.
            ClickableText(
                text = text,
                style = TextStyle(color = Muted, fontSize = 11.sp, textAlign = TextAlign.Start),
                onClick = { offset ->
                    text.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { onOpen(it.item) }
                },
            )
        }
    }
}

/** A card of label/value rows. Values with a filter are shown as accent chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpecGroup(
    title: String,
    accent: Color,
    rows: List<Pair<String, List<Spec>>>,
    onFilterDevices: (((HandheldFilter) -> HandheldFilter)) -> Unit,
) {
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = accent)
        rows.forEachIndexed { i, (label, specs) ->
            if (i > 0) HorizontalDivider(color = Muted.copy(alpha = 0.12f))
            Row(verticalAlignment = Alignment.Top) {
                if (label.isNotEmpty()) Text(label, color = Muted, fontSize = 12.sp, modifier = Modifier.width(92.dp).padding(top = 6.dp))
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    specs.forEach { s ->
                        val apply = s.apply
                        if (apply != null) {
                            Text(
                                s.text + "  ›",
                                modifier = Modifier.clip(RoundedCornerShape(50))
                                    .background(accent.copy(alpha = 0.14f))
                                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                                    .padFocus(RoundedCornerShape(50)).clickable { onFilterDevices(apply) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            )
                        } else Text(s.text, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }
    }
}

private data class CompatEntry(val game: games.androidports.core.Game, val rating: String, val count: Int, val similar: Boolean)

/** Lower-case processor name without spaces, punctuation or a leading "Qualcomm"/"MediaTek", for loose matching. */
private fun chipKey(name: String): String =
    name.lowercase().replace("qualcomm", "").replace("mediatek", "").replace("unisoc", "").replace("rockchip", "")
        .filter { it.isLetterOrDigit() }

/** Full-screen pictures: swipe or use the D-pad / arrow keys to move between them; tap outside or Back to close. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ImageViewer(pictures: List<String>, start: Int, catalog: Catalog, name: String, onClose: () -> Unit) {
    // The page's selector stays hidden behind the picture while it's open, so it doesn't distract.
    HidePageSelector()
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        FocusRingHost {
        DialogBlurBehind(dim = 0.8f)
        val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = start.coerceIn(0, (pictures.size - 1).coerceAtLeast(0))) { pictures.size }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        val quiet = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Box(
            Modifier.fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }; true }
                        androidx.compose.ui.input.key.Key.DirectionRight -> { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(pictures.lastIndex)) }; true }
                        androidx.compose.ui.input.key.Key.ButtonB, androidx.compose.ui.input.key.Key.Escape -> { onClose(); true }
                        else -> false
                    }
                }
                .clickable(interactionSource = quiet, indication = null, onClick = onClose),
        ) {
            // Pinch to zoom (double tap zooms in or out); while zoomed in, swiping moves the picture, not to the next one.
            var zoomed by remember { mutableStateOf(false) }
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                pageSpacing = 16.dp,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    ZoomableBox(Modifier.fillMaxWidth(), active = pager.currentPage == page, onZoomed = { zoomed = it }) {
                        AsyncImage(
                            model = catalog.imageUrl(pictures[page]),
                            contentDescription = name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
            if (pictures.size > 1) {
                Row(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pictures.indices.forEach { i ->
                        val on = i == pager.currentPage
                        Box(Modifier.size(if (on) 8.dp else 6.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.White.copy(alpha = 0.4f)))
                    }
                }
            }
            Text(
                "✕", color = Color.White, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).clip(RoundedCornerShape(50))
                    .background(Color(0x66000000)).padFocus(RoundedCornerShape(50)).clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
            }
    }
}

/** One report on a device page: the game's cover and name, how it ran, the tester's specs and their notes in a drop-down. */
@Composable
private fun DeviceReportRow(r: games.androidports.core.Report, similar: Boolean, catalog: Catalog, onOpenGame: (String) -> Unit) {
    val game = catalog.game(r.gameId) ?: return
    val notes = r.notes?.takeIf { it.isNotBlank() }
    var open by remember(r.id) { mutableStateOf(false) }
    // D-pad: Down from the report goes to its Notes (small, at the left, so the D-pad would otherwise skip past it to
    // the next report), and Up from Notes back to the report.
    val rowReq = remember { androidx.compose.ui.focus.FocusRequester() }
    val notesReq = remember { androidx.compose.ui.focus.FocusRequester() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TagBg)
            .then(if (similar) Modifier.border(1.dp, SiteBlue.copy(alpha = 0.45f), RoundedCornerShape(12.dp)) else Modifier)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().focusRequester(rowReq).focusProperties { if (notes != null) down = notesReq }
                .clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).clickable { onOpenGame(game.id) },
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(game, catalog.imageUrl(game.cover), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(48.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(game.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (similar) {
                    Text(
                        "SIMILAR DEVICE", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(SiteBlue.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                DeviceLine(r, catalog, 12)
                r.otherSpecs?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 11.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            RatingChip(r.rating, solid = true)
        }
        if (notes != null) {
            Row(
                Modifier.focusRequester(notesReq).focusProperties { up = rowReq }
                    .clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { open = !open }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (open) "Hide Notes" else "Notes", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft)
                Icon(if (open) ApIcons.ArrowUp else ApIcons.ArrowDown, null, tint = AccentSoft, modifier = Modifier.size(14.dp))
            }
            androidx.compose.animation.AnimatedVisibility(open) { Text(notes, fontSize = 13.sp) }
        }
    }
}

/**
 * Where this device sits among all catalog devices: a row of tier segments from the slowest tier to the fastest, with
 * its own tier lit up and named.
 */
@Composable
private fun PerformanceScale(h: games.androidports.core.Handheld, catalog: Catalog) {
    val tiers = remember(catalog) { catalog.handhelds.performanceLowToHigh() }
    val tier = h.performance ?: return
    val idx = tiers.indexOf(tier)
    if (idx < 0 || tiers.size < 2) return
    // Cool violet for the slowest tier, warming through cyan, green and yellow to red for the fastest.
    val colors = listOf(Color(0xFF818CF8), Color(0xFF22D3EE), Color(0xFF34D399), Color(0xFFA3E635), Color(0xFFFACC15), Color(0xFFFB923C), Color(0xFFF87171))
    fun colorAt(i: Int): Color {
        val t = i.toFloat() / (tiers.size - 1).coerceAtLeast(1) * (colors.size - 1)
        val a = t.toInt().coerceIn(0, colors.lastIndex)
        val b = (a + 1).coerceAtMost(colors.lastIndex)
        return androidx.compose.ui.graphics.lerp(colors[a], colors[b], t - a)
    }
    val color = colorAt(idx)
    val start = colorAt(0)
    // Where along the line this tier sits (0 = slowest, 1 = fastest). The line fills in when the page opens.
    val target = idx.toFloat() / (tiers.size - 1)
    var shown by remember(h.id) { mutableStateOf(false) }
    LaunchedEffect(h.id) { shown = true }
    val t by androidx.compose.animation.core.animateFloatAsState(
        if (shown) target else 0f, androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "perfLine",
    )
    // The glow grows with power: none at all for the slowest tier, a soft halo for the fastest. It eases in
    // (squared), so the lower tiers stay plain.
    val glow = target * target
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("PERFORMANCE", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = Muted)
        Text(tier, fontSize = 22.sp, fontWeight = FontWeight.Black, color = color, maxLines = 1)
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(16.dp)) {
            val lineH = 6.dp.toPx()
            val cy = size.height / 2f
            val r = lineH / 2f
            val dotR = 7.dp.toPx()
            // Keep the dot inside the card at both ends.
            val x = dotR + (size.width - dotR * 2) * t
            // Empty track.
            drawRoundRect(Color(0xFF2A2240), topLeft = androidx.compose.ui.geometry.Offset(0f, cy - r),
                size = androidx.compose.ui.geometry.Size(size.width, lineH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
            val fillW = x.coerceAtLeast(lineH)
            val fillBrush = Brush.horizontalGradient(listOf(start, color), startX = 0f, endX = fillW)
            // Glow behind the filled part and the dot, drawn blurred.
            // (Blur needs Android 9+; older devices just skip the glow.)
            if (glow > 0.001f && android.os.Build.VERSION.SDK_INT >= 28) {
                drawIntoCanvas { canvas ->
                    val paint = androidx.compose.ui.graphics.Paint()
                    val fp = paint.asFrameworkPaint()
                    fp.isAntiAlias = true
                    fp.color = color.copy(alpha = ((0x40 + 0x9f * glow) / 2f / 255f).coerceIn(0f, 1f)).toArgb()
                    fp.maskFilter = android.graphics.BlurMaskFilter(((2f + 9f * glow) / 2f).dp.toPx().coerceAtLeast(0.5f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                    val spread = (0.5f + 1.5f * glow).dp.toPx()
                    canvas.drawRoundRect(-spread, cy - r - spread, fillW + spread, cy + r + spread, r + spread, r + spread, paint)
                    val dotSpread = (1f * glow).dp.toPx()
                    fp.maskFilter = android.graphics.BlurMaskFilter(((3f + 10f * glow) / 2f).dp.toPx().coerceAtLeast(0.5f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(androidx.compose.ui.geometry.Offset(x, cy), dotR + dotSpread, paint)
                }
            }
            // Filled part, then the dot: tier colour with a white rim.
            drawRoundRect(fillBrush, topLeft = androidx.compose.ui.geometry.Offset(0f, cy - r),
                size = androidx.compose.ui.geometry.Size(fillW, lineH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
            drawCircle(Color.White, radius = dotR, center = androidx.compose.ui.geometry.Offset(x, cy))
            drawCircle(color, radius = dotR - 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, cy))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(tiers.first(), fontSize = 9.sp, color = Muted, modifier = Modifier.weight(1f))
            Text(tiers.last(), fontSize = 9.sp, color = Muted)
        }
    }
}

/**
 * An eye-catching badge under the device's name: how many compatibility reports it has, how games run on it on
 * average (tinted by that rating), and how many games were tried. Tap (or A) to jump down to the reports.
 */
@Composable
private fun DeviceReportsBadge(reports: List<games.androidports.core.Report>, onClick: () -> Unit) {
    val average = remember(reports) {
        val ranks = reports.map { ratingRank(it.rating) }.filter { it >= 0 }
        if (ranks.isEmpty()) null else RATINGS[Math.round(ranks.average()).toInt().coerceIn(0, RATINGS.lastIndex)]
    }
    val games = remember(reports) { reports.map { it.gameId }.distinct().size }
    val tone = average?.let { ratingColor(it) } ?: AccentSoft
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(tone.copy(alpha = 0.26f), SitePurple.copy(alpha = 0.16f), SitePink.copy(alpha = 0.12f))))
            .border(1.dp, Brush.linearGradient(listOf(tone.copy(alpha = 0.7f), SitePink.copy(alpha = 0.35f))), shape)
            .padFocus(shape).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(tone, tone.copy(alpha = 0.55f)))),
            contentAlignment = Alignment.Center,
        ) { Text("${reports.size}", color = Color.White, fontSize = if (reports.size >= 100) 15.sp else 19.sp, fontWeight = FontWeight.Black) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (reports.size == 1) "Compatibility report" else "Compatibility reports",
                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
            )
            Text(
                listOfNotNull(average?.let { "Runs $it on average" }, "$games game" + if (games == 1) "" else "s").joinToString(" · "),
                fontSize = 12.sp, color = Muted, maxLines = 1,
            )
        }
        average?.let { RatingChip(it, solid = true) }
        Text("›", fontSize = 22.sp, color = Muted)
    }
}
