package games.androidports.app.ui

import games.androidports.app.StickNoRefresh

import androidx.compose.ui.input.nestedscroll.nestedScroll

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import games.androidports.core.Catalog
import games.androidports.core.Report
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.fillMaxHeight
import games.androidports.app.UiState
import games.androidports.app.ViewMode
import games.androidports.app.DeviceProfile
import games.androidports.core.CompatFilter
import games.androidports.core.CompatSort
import games.androidports.core.DeviceMatch
import games.androidports.core.countValues
import games.androidports.core.filtered
import games.androidports.core.toggle
import games.androidports.core.foldForSearch

@Composable
fun ratingColor(rating: String): Color = when (rating) {
    "Perfect" -> Color(0xFF34D399)
    "Great" -> Color(0xFF86EFAC)
    "Good" -> Color(0xFFFACC15)
    "Playable" -> Color(0xFFFB923C)
    "Poor" -> Color(0xFFF4604A)
    "Unplayable" -> Color(0xFFEF4444)
    else -> Muted
}

/** Deeper tone of each rating, so white text stays readable on a solid fill. */
fun ratingSolid(rating: String): Color = when (rating) {
    "Perfect" -> Color(0xFF059669)
    "Great" -> Color(0xFF16A34A)
    "Good" -> Color(0xFFCA9A04)
    "Playable" -> Color(0xFFEA7A0C)
    "Poor" -> Color(0xFFDC3F28)
    "Unplayable" -> Color(0xFFB91C1C)
    else -> Color(0xFF6B7280)
}

@Composable
fun RatingChip(rating: String, modifier: Modifier = Modifier, solid: Boolean = false) {
    val c = ratingColor(rating)
    val solidColor = ratingSolid(rating)
    val shape = RoundedCornerShape(8.dp)
    val glow = solid && rating == "Perfect"
    // Solid chips sit on cover art: ~80% fill so the art shows through a little, plus a small drop shadow beneath.
    Text(
        rating,
        modifier = modifier
            .then(
                if (!solid) Modifier
                else if (glow) Modifier.shadow(6.dp, shape, ambientColor = Color(0xFF34D399), spotColor = Color(0xFF34D399))
                else Modifier.shadow(3.dp, shape),
            )
            .clip(shape)
            .background(
                when {
                    glow -> Brush.linearGradient(listOf(Color(0xFF4ADE80).copy(alpha = 0.95f), Color(0xFF0D9488).copy(alpha = 0.95f)))
                    solid -> Brush.verticalGradient(listOf(solidColor.copy(alpha = 0.8f), solidColor.copy(alpha = 0.8f)))
                    else -> Brush.verticalGradient(listOf(c.copy(alpha = 0.18f), c.copy(alpha = 0.18f)))
                },
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = if (solid) Color.White else c,
        fontSize = if (solid) 11.sp else 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

/** How a report's device relates to the one the app is running on. */
internal enum class DeviceAffinity(val label: String) { Matching("Matching Device"), Similar("Similar Device") }

/** A small tag beside a report's device name: green for the same device, lavender for the same processor or GPU. */
@Composable
internal fun AffinityTag(a: DeviceAffinity, modifier: Modifier = Modifier) {
    val tone = if (a == DeviceAffinity.Matching) SiteGreen else AccentSoft
    Text(
        a.label, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = tone, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(tone.copy(alpha = 0.16f))
            .border(1.dp, tone.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

/** Processor names folded for comparing ("Qualcomm Snapdragon 8 Gen 2" → "snapdragon8gen2"). */
private fun procKey(name: String): String =
    name.lowercase().replace("qualcomm", "").replace("mediatek", "").replace("unisoc", "").replace("rockchip", "")
        .replace("samsung", "").filter { it.isLetterOrDigit() }

/** GPU names folded for comparing ("Adreno (TM) 650" → "adreno650"). */
private fun gpuKey(name: String): String =
    name.lowercase().replace("(tm)", "").replace("™", "").replace("qualcomm", "").replace("arm", "").filter { it.isLetterOrDigit() }

/** Same chip when one folded name equals the other, or ends with it ("snapdragon8gen2" / "8gen2"). */
private fun sameKey(a: String, b: String): Boolean =
    a.length >= 4 && b.length >= 4 && (a == b || a.endsWith(b) || b.endsWith(a))

/**
 * Matching when the report's device is this one (same catalog device, or the same name); Similar when it has the same
 * processor (e.g. Snapdragon 8 Gen 2) or the exact same GPU (e.g. Adreno 650); otherwise null.
 */
internal fun deviceAffinity(r: Report, catalog: Catalog, me: DeviceProfile?): DeviceAffinity? {
    me ?: return null
    val theirs = reportHandheld(r, catalog)
    val mine = me.handheld
    if (mine != null && theirs != null && mine.id == theirs.id) return DeviceAffinity.Matching
    if (!r.deviceName.isNullOrBlank() && (r.deviceName.equals(me.name, true) || r.deviceName.equals(mine?.name, true))) return DeviceAffinity.Matching
    val myProcs = (listOfNotNull(me.processor) + mine?.chipsets.orEmpty().mapNotNull { it.name }).map(::procKey)
    val theirProcs = (listOfNotNull(r.processor) + theirs?.chipsets.orEmpty().mapNotNull { it.name }).map(::procKey)
    if (myProcs.any { m -> theirProcs.any { t -> sameKey(m, t) } }) return DeviceAffinity.Similar
    val myGpu = (me.gpu ?: mine?.gpu)?.let(::gpuKey)
    val theirGpu = theirs?.gpu?.let(::gpuKey)
    if (myGpu != null && theirGpu != null && sameKey(myGpu, theirGpu) && myGpu.any { it.isDigit() }) return DeviceAffinity.Similar
    return null
}

internal enum class DeviceKind { Handheld, Phone, Tablet }

/** Handheld unless the device is a phone or tablet. Unlisted devices are judged by name. */
internal fun reportHandheld(r: Report, catalog: Catalog) =
    r.deviceId?.let(catalog::handheld) ?: catalog.handheldNamed(r.deviceName)

internal fun deviceKind(r: Report, catalog: Catalog): DeviceKind {
    val h = reportHandheld(r, catalog)
    if (h != null) {
        val meta = listOfNotNull(h.type, h.formFactor).joinToString(" ").lowercase()
        return when {
            "tablet" in meta -> DeviceKind.Tablet
            "phone" in meta -> DeviceKind.Phone
            else -> DeviceKind.Handheld
        }
    }
    val n = r.deviceName.orEmpty().lowercase()
    return if (Regex("\\b(tab|tablet|pad|ipad)\\b").containsMatchIn(n)) DeviceKind.Tablet else DeviceKind.Phone
}

internal fun DeviceKind.icon(): ImageVector = when (this) {
    DeviceKind.Handheld -> ApIcons.Controller
    DeviceKind.Phone -> ApIcons.Smartphone
    DeviceKind.Tablet -> ApIcons.Tablet
}

@Composable
internal fun DeviceLine(r: Report, catalog: Catalog, fontSize: Int, affinity: DeviceAffinity? = null, showVersion: Boolean = true) {
    val name = r.deviceName ?: return
    Column {
    val kind = remember(r, catalog) { deviceKind(r, catalog) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(kind.icon(), contentDescription = kind.name, tint = Muted, modifier = Modifier.size((fontSize + 2).dp))
        Text(name, color = Muted, fontSize = fontSize.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (affinity != null) AffinityTag(affinity, Modifier.padding(start = 2.dp))
    }
    r.processor?.takeIf { it.isNotBlank() }?.let { ChipLine(it, fontSize - 1) }
    // The port version tested, when given (left out on the Compatibility page's grid and rows).
    if (showVersion) r.portVersion?.takeIf { it.isNotBlank() }?.let { Text("Port $it", color = Muted, fontSize = (fontSize - 1).sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val ram = r.ram?.takeIf { it.isNotBlank() }
    val whenText = relativeDay(r.submitted)
    if (ram != null || whenText != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (ram != null) {
                Icon(ApIcons.Ram, contentDescription = "RAM", tint = Muted, modifier = Modifier.size(fontSize.dp))
                Text(ram, color = Muted, fontSize = (fontSize - 1).sp, maxLines = 1)
            }
            if (whenText != null) Text(if (ram != null) "· $whenText" else whenText, color = Muted.copy(alpha = 0.8f), fontSize = (fontSize - 1).sp, maxLines = 1)
        }
    }
    }
}

/** Community compatibility reports across all games (the website's /compatibility page). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CompatScreen(
    state: UiState,
    device: DeviceProfile?,
    onFilter: ((CompatFilter) -> CompatFilter) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onToggleSaved: (String) -> Unit,
    onOpenGame: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
) {
    val catalog = state.catalog ?: return
    val filter = state.compatFilter
    val listView = state.settings.compatView == ViewMode.List
    val match = remember(device) { device?.toMatch() ?: DeviceMatch() }
    val list = remember(catalog, filter, match) { catalog.reports.filtered(filter, catalog, match) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    val searchContext = androidx.compose.ui.platform.LocalContext.current
    val width = LocalConfiguration.current.screenWidthDp
    val narrow = width < 480
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    ScrollToTopOnChange(gridState, filter)
    // Nothing is highlighted on this page, so any change to search, sort or filters starts at the top.
    val change: ((CompatFilter) -> CompatFilter) -> Unit = { t ->
        onFilter(t)
        scope.launch { gridState.scrollToItem(0) }
    }
    val search: @Composable (Modifier) -> Unit = { m ->
        SearchBar(
            filter.query, { q -> change { it.copy(query = q) } }, if (narrow) "Search reports" else "Search games, devices, processors", m,
            onFocusChange = { f -> searchActive = f; if (!f) RecentSearches.add(searchContext, "compat", filter.query) },
            onSearch = { RecentSearches.add(searchContext, "compat", filter.query) },
            activateOnSignal = true,
        )
    }
    val sort: @Composable (Boolean) -> Unit = { c ->
        SortControl(
            options = CompatSort.entries, selected = filter.sort, label = { it.label }, descending = filter.descending(),
            onSelect = { s -> change { it.copy(sort = s, sortReversed = false) } },
            onToggleDirection = { change { it.copy(sortReversed = !it.sortReversed) } },
            compact = c,
        )
    }

    Column(modifier.fillMaxSize()) {
        ToolbarRow(
            search = search,
            sort = { c -> sort(c) },
            view = state.settings.compatView,
            onView = onViewMode,
            // A rating picked with the tabs (Perfect, Playable…) isn't counted as a filter here.
            filterCount = filter.activeCount() - (if (filter.ratings.size == 1) 1 else 0),
            onFilters = { showFilters = true },
            query = filter.query,
            placeholder = "Search reports",
        )
        RecentSearchStrip("compat", searchActive, filter.query, { q -> change { it.copy(query = q) } })
        // Rating tabs on a dock-style rail; the fill slides between them and takes on the rating's colour.
        val ratingTabs = listOf("All") + RATINGS.reversed()
        val ratingSel = when {
            filter.ratings.isEmpty() -> 0
            filter.ratings.size == 1 -> ratingTabs.indexOf(filter.ratings.first())
            else -> -1
        }
        val selRating = ratingTabs.getOrNull(ratingSel)
        val f1 by androidx.compose.animation.animateColorAsState(if (selRating == null || selRating == "All") Color(0xFFE040A8) else ratingSolid(selRating), label = "ratingFill1")
        val f2 by androidx.compose.animation.animateColorAsState(if (selRating == null || selRating == "All") Color(0xFFA64DF0) else androidx.compose.ui.graphics.lerp(ratingSolid(selRating), Color.Black, 0.25f), label = "ratingFill2")
        SwipeTabsHandler { dir ->
            val target = maxOf(ratingSel, 0) + dir
            if (target < 0 || target > ratingTabs.lastIndex) false
            else {
                if (target == 0) change { it.copy(ratings = emptySet()) } else change { it.copy(ratings = setOf(ratingTabs[target])) }
                true
            }
        }
        RailTabs(
            labels = ratingTabs,
            selected = ratingSel,
            indicator = Brush.horizontalGradient(listOf(f1, f2)),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            onPick = { i ->
                if (i == 0) change { it.copy(ratings = emptySet()) }
                else { val r = ratingTabs[i]; change { f -> f.copy(ratings = if (f.ratings == setOf(r)) emptySet() else setOf(r)) } }
            },
        )
        RegisterTabStrip(TabStrip(ratingTabs, ratingSel, { i ->
            if (i == 0) change { it.copy(ratings = emptySet()) }
            else { val r = ratingTabs[i]; change { f -> f.copy(ratings = if (f.ratings == setOf(r)) emptySet() else setOf(r)) } }
        }))
        // Pull down to refresh the catalog (and with it, the latest approved reports).
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = state.syncing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        LazyVerticalGrid(
            state = gridState,
            columns = when {
                listView -> GridCells.Fixed(1)
                else -> GridCells.Adaptive((state.settings.gridSize.minCellDp - 6).dp)
            },
            modifier = Modifier.fillMaxSize().nestedScroll(StickNoRefresh),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = DockClearance),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("No reports match.", color = Muted) }
            }
            items(list, key = { it.id }, contentType = { if (listView) "row" else "tile" }) { r ->
                val saved = r.gameId in state.favorites
                if (listView) ReportRow(r, catalog, saved, { onToggleSaved(r.gameId) }, onOpenGame)
                else ReportTile(r, catalog, saved, { onToggleSaved(r.gameId) }, onOpenGame)
            }
            // Your Recent Hand closes every main page.
            item(span = { GridItemSpan(maxLineSpan) }, key = "recentHand", contentType = "recentHand") {
                RecentHandRail(catalog, Modifier.padding(top = 12.dp))
            }
        }
        }
    }

    if (showFilters) {
        val devices = remember(catalog) { catalog.reports.countValues { listOfNotNull(it.deviceName) }.take(60).map { it.first } }
        val rams = remember(catalog) { catalog.reports.countValues { listOfNotNull(it.ram) }.map { it.first }.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 } }
        val detected = listOfNotNull(device?.processor, device?.ram).joinToString(" · ")
        FilterDialog(
            title = "Filters",
            keyCount = 3,
            groups = listOf(
                FilterGroup.Toggle(
                    "Matches My Device",
                    filter.matchMyDevice,
                    { v -> change { it.copy(matchMyDevice = v) } },
                    if (match.known) "Reports from a similar chip and RAM: $detected" else "Couldn't tell this device's chip or RAM, so this has no effect.",
                ),
                FilterGroup.Chips("Rating", RATINGS.reversed(), filter.ratings, { v -> change { it.copy(ratings = it.ratings.toggle(v)) } }),
                FilterGroup.Chips("Device", devices, filter.devices, { v -> change { it.copy(devices = it.devices.toggle(v)) } }),
                FilterGroup.Chips("RAM", rams, filter.rams, { v -> change { it.copy(rams = it.rams.toggle(v)) } }),
            ),
            resultText = "Show ${list.size} reports",
            onClear = { change { it.cleared() } },
            onDismiss = { showFilters = false },
        )
    }
}

/** Grid view: compact cover art with the rating pinned top-left and the device underneath. */
@Composable
private fun ReportTile(r: Report, catalog: Catalog, saved: Boolean, onToggleSaved: () -> Unit, onOpenGame: (String) -> Unit) {
    val game = catalog.game(r.gameId)
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            // Highlighted with the controller: X saves (hearts) this report's game, like on the Games page.
            .onFocusChanged { focused = it.isFocused; if (game != null) FocusedGame.note(r.gameId, it.isFocused) }
            .focusBorder(focused)
            .clip(CardShape)
            .background(CardBg)
            // Opens the game page at this report, with its notes open.
            .clickable(enabled = game != null) { PageHints.openReport = r.id; onOpenGame(r.gameId) }
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box {
            CoverImage(game, catalog.imageUrl(game?.cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
            )
            RatingChip(r.rating, Modifier.align(Alignment.TopStart).padding(4.dp), solid = true)
            if (game != null) HeartButton(saved, onToggleSaved, Modifier.align(Alignment.TopEnd).padding(3.dp), size = 24.dp)
        }
        Text(game?.name ?: "Unknown game", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(LocalAp.current.tagBg).padding(horizontal = 5.dp, vertical = 4.dp)) {
            DeviceLine(r, catalog, 10, showVersion = false)
        }
    }
}

/** List view: a compact row. Device specs stay visible; the notes sit in a dropdown. */
@Composable
private fun ReportRow(r: Report, catalog: Catalog, saved: Boolean, onToggleSaved: () -> Unit, onOpenGame: (String) -> Unit) {
    val game = catalog.game(r.gameId)
    var focused by remember { mutableStateOf(false) }
    var showNotes by remember(r.id) { mutableStateOf(false) }
    val notes = r.notes?.takeIf { it.isNotBlank() }
    Row(
        Modifier
            .fillMaxWidth()
            // Highlighted with the controller: X saves (hearts) this report's game, like on the Games page.
            .onFocusChanged { focused = it.isFocused; if (game != null) FocusedGame.note(r.gameId, it.isFocused) }
            .focusBorder(focused)
            .clip(CardShape)
            .background(CardBg)
            .clickable(enabled = game != null) { onOpenGame(r.gameId) }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(game, catalog.imageUrl(game?.cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.height(84.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // The rating leads the text, beside the name, instead of sitting on the cover.
            RatingChip(r.rating, solid = true)
            Text(game?.name ?: "Unknown game", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DeviceLine(r, catalog, 12, showVersion = false)
            r.otherSpecs?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (notes != null) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { showNotes = !showNotes }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (showNotes) "Hide notes" else "Notes", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft)
                    Icon(if (showNotes) ApIcons.ArrowUp else ApIcons.ArrowDown, null, tint = AccentSoft, modifier = Modifier.size(14.dp))
                }
                AnimatedVisibility(showNotes) { Text(notes, fontSize = 12.sp) }
            }
        }
        if (game != null) HeartButton(saved, onToggleSaved, size = 34.dp, scrim = false)
    }
}
