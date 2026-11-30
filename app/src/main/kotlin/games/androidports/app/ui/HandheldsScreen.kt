package games.androidports.app.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import kotlinx.coroutines.launch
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
import games.androidports.app.UiState
import games.androidports.app.ViewMode
import games.androidports.core.Catalog
import games.androidports.core.Handheld
import games.androidports.core.FUNCTIONALITY
import games.androidports.core.HandheldFilter
import games.androidports.core.HandheldSort
import games.androidports.core.performanceLowToHigh
import games.androidports.core.priceTiersLowToHigh
import games.androidports.core.reportsForDevice
import games.androidports.core.countValues
import games.androidports.core.sortedBySize
import games.androidports.core.filtered
import games.androidports.core.toggle

fun priceText(p: Double): String = "$" + "%.0f".format(p)

fun couponBadge(h: Handheld): String? = h.coupons.firstOrNull()?.amount?.takeIf { it.isNotBlank() }?.let { "$it off" }

@Composable
fun HandheldsScreen(
    state: UiState,
    onFilter: ((HandheldFilter) -> HandheldFilter) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Kept by the app (like the Games grid's), so coming back to Devices lands exactly where you left it. */
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState(),
) {
    val catalog = state.catalog ?: return
    val filter = state.handheldFilter
    val listView = state.settings.handheldsView == ViewMode.List
    val reportCounts = catalog.deviceReportCounts
    val list = remember(catalog, filter) { catalog.handhelds.filtered(filter, reportCounts) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    val searchContext = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    ScrollToTopOnChange(gridState, filter)
    // Any change to search, sort or filters starts the list back at the top.
    val change: ((HandheldFilter) -> HandheldFilter) -> Unit = { t ->
        onFilter(t)
        scope.launch { gridState.scrollToItem(0) }
    }

    Column(modifier.fillMaxSize()) {
        val phone = LocalConfiguration.current.screenWidthDp < 600
        val search: @Composable (Modifier) -> Unit = { m ->
            SearchBar(
                filter.query, { q -> change { it.copy(query = q) } }, if (phone) "Search devices" else "Search handhelds, brands, chipsets", m,
                onFocusChange = { f -> searchActive = f; if (!f) RecentSearches.add(searchContext, "devices", filter.query) },
                onSearch = { RecentSearches.add(searchContext, "devices", filter.query) },
                activateOnSignal = true,
            )
        }
        val sort: @Composable (Boolean) -> Unit = { c ->
            SortControl(
                options = HandheldSort.entries, selected = filter.sort, label = { it.label }, descending = filter.descending(),
                onSelect = { s -> change { it.copy(sort = s, sortReversed = false) } },
                onToggleDirection = { change { it.copy(sortReversed = !it.sortReversed) } },
                directionLabels = { it.ascLabel to it.descLabel },
                compact = c,
            )
        }
        ToolbarRow(
            search = search,
            sort = { c -> sort(c) },
            view = state.settings.handheldsView,
            onView = onViewMode,
            filterCount = filter.activeCount(),
            onFilters = { showFilters = true },
            query = filter.query,
            placeholder = "Search devices",
        )
        RecentSearchStrip("devices", searchActive, filter.query, { q -> change { it.copy(query = q) } })
        val featured = remember(catalog) {
            catalog.handhelds.filter { it.featured }.take(5).ifEmpty {
                catalog.handhelds.filter { h -> h.flares.any { it.contains("staff pick", true) } }.sortedByDescending { it.released ?: "" }.take(5)
            }
        }
        LazyVerticalGrid(
            state = gridState,
            // Always at least two devices per row in grid view, even on a narrow phone in portrait.
            // Grid cells follow the Cover Size setting, like the game grids.
            columns = if (listView) GridCells.Fixed(1) else GridCells.Adaptive((state.settings.gridSize.minCellDp + 10).dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = DockClearance),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Featured devices sit on top while nothing is searched or filtered.
            if (featured.isNotEmpty() && filter.query.isBlank() && filter.activeCount() == 0) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "featured", contentType = "featured") {
                    FeaturedDevices(featured, catalog, reportCounts, onOpen)
                }
            }
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("No handhelds match.", color = Muted) }
            }
            items(list, key = { it.id }, contentType = { if (listView) "row" else "card" }) { h ->
                val url = catalog.imageUrl(h.hero ?: h.images.firstOrNull())
                val reports = reportCounts[h.id] ?: 0
                if (listView) HandheldRow(h, url, reports, filter.sort) { onOpen(h.id) } else HandheldCard(h, url, { onOpen(h.id) }, reports = reports, dense = true, sort = filter.sort)
            }
            // Your Recent Hand closes every main page.
            item(span = { GridItemSpan(maxLineSpan) }, key = "recentHand", contentType = "recentHand") {
                RecentHandRail(catalog, Modifier.padding(top = 12.dp))
            }
        }
    }

    if (showFilters) {
        val all = catalog.handhelds
        fun chips(title: String, options: List<String>, selected: Set<String>, update: (HandheldFilter, Set<String>) -> HandheldFilter) =
            FilterGroup.Chips(title, options, selected, { v -> onFilter { f -> update(f, selected.toggle(v)) } })
        FilterDialog(
            title = "Filters",
            keyCount = 4,
            groups = listOf(
                chips("Brand", all.countValues { listOfNotNull(it.company) }.map { it.first }.sorted(), filter.brands) { f, s -> f.copy(brands = s) },
                chips("Performance", all.performanceLowToHigh(), filter.performance) { f, s -> f.copy(performance = s) },
                chips("Price Range", all.priceTiersLowToHigh(), filter.priceTiers) { f, s -> f.copy(priceTiers = s) },
                chips("Functionality", FUNCTIONALITY, filter.functionality) { f, s -> f.copy(functionality = s) },
                chips("Type", all.countValues { listOfNotNull(it.type) }.map { it.first }, filter.types) { f, s -> f.copy(types = s) },
                chips("Form Factor", all.countValues { listOfNotNull(it.formFactor) }.map { it.first }, filter.formFactors) { f, s -> f.copy(formFactors = s) },
                chips("Size", all.countValues { listOfNotNull(it.size) }.map { it.first }.sortedBySize(), filter.sizes) { f, s -> f.copy(sizes = s) },
                chips("Chipset Maker", all.countValues { h -> h.chipsets.mapNotNull { it.manufacturer } }.map { it.first }, filter.chipMakers) { f, s -> f.copy(chipMakers = s) },
                chips("Processor", all.countValues { h -> h.chipsets.mapNotNull { it.name } }.map { it.first }.sortedBy { it.lowercase() }, filter.chipsets) { f, s -> f.copy(chipsets = s) },
                chips("RAM", all.countValues { it.ram }.map { it.first }.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }, filter.ram) { f, s -> f.copy(ram = s) },
                chips("Features", all.countValues { it.features }.map { it.first }.sorted(), filter.features) { f, s -> f.copy(features = s) },
                chips("Controls", all.countValues { it.controls }.map { it.first }.sorted(), filter.controls) { f, s -> f.copy(controls = s) },
            ),
            resultText = "Show ${list.size} devices",
            onClear = { onFilter { it.cleared() } },
            onDismiss = { showFilters = false },
        )
    }
}

private fun Handheld.isStaffPick() = flares.any { it.contains("staff pick", ignoreCase = true) }

/** Price, and the coupon if there is one; only shown while the list is sorted by price. */
@Composable
private fun PriceLine(h: Handheld, fontSize: Int) {
    if (h.price == null && couponBadge(h) == null) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        h.price?.let { Text(priceText(it), fontSize = (fontSize + 2).sp, fontWeight = FontWeight.ExtraBold) }
        couponBadge(h)?.let {
            Text(
                it,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.SemiBold,
                color = Good,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x3334D399)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun ReleasedLine(h: Handheld, fontSize: Int, short: Boolean = false) {
    (if (short) apDate(h.released) else prettyDate(h.released))?.let { Text("Released $it", fontSize = fontSize.sp, color = Muted, maxLines = 1) }
}

/** The small spec lines (chipset, size, RAM, form) that share one icon-plus-text look. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SpecLines(h: Handheld, fontSize: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        h.chipsets.firstOrNull()?.name?.let { ChipLine(it, fontSize) }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            h.size?.let { SpecLine(ApIcons.Screen, it, fontSize) }
            h.ram.takeIf { it.isNotEmpty() }?.let { SpecLine(ApIcons.Ram, it.joinToString("/"), fontSize) }
            h.formFactor?.let { SpecLine(ApIcons.Smartphone, it, fontSize) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FeatureTags(h: Handheld, max: Int) {
    val feats = h.features.take(max)
    if (feats.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        feats.forEach { Tag(it) }
    }
}

@Composable
private fun StaffPickTag(modifier: Modifier = Modifier) {
    Text(
        "★ Staff Pick",
        modifier = modifier.clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFF2E9F))))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    )
}

/** Device picture on a see-through backdrop, with the Staff Pick and Reports badges laid over it. */
@Composable
private fun DevicePicture(h: Handheld, imageUrl: String?, reports: Int, modifier: Modifier, pad: Int, showStaffPick: Boolean = true) {
    Box(modifier.deviceBackdrop(), contentAlignment = Alignment.Center) {
        AsyncImage(imageUrl, contentDescription = h.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(pad.dp))
        if (showStaffPick && h.isStaffPick()) StaffPickTag(Modifier.align(Alignment.TopStart).padding(4.dp))
        if (reports > 0) ReportsPill(reports, Modifier.align(Alignment.BottomStart).padding(4.dp))
    }
}

/** List-view version of a handheld card. */
@Composable
private fun HandheldRow(h: Handheld, imageUrl: String?, reports: Int, sort: HandheldSort, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused)
            .clip(CardShape)
            .background(CardBg)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DevicePicture(h, imageUrl, reports, Modifier.height(96.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)), 4)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BrandAndModel(h, 15)
            SpecLines(h, 12)
            FeatureTags(h, 4)
            if (sort == HandheldSort.Price) PriceLine(h, 11)
            if (sort == HandheldSort.Released) ReleasedLine(h, 11)
        }
        // Wide screens: a column of key facts fills the right side of the row.
        if (LocalConfiguration.current.screenWidthDp >= 600) {
            val facts = listOfNotNull(
                h.performance?.let { "Performance" to it },
                h.androidVersions.lastOrNull()?.let { "Android" to it },
                apDate(h.released)?.let { "Released" to it },
                h.aspectRatio?.let { "Aspect" to it },
                (if (h.activeCooling == true) "Cooling" to "Active" else null),
                (if (h.videoOut == true) "Video Out" to "Yes" else null),
                h.price?.let { "Price" to priceText(it) },
            ).take(6)
            Column(
                Modifier.width(260.dp).clip(RoundedCornerShape(10.dp)).background(LocalAp.current.tagBg).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                facts.forEach { (k, v) ->
                    Row {
                        Text(k, fontSize = 11.sp, color = Muted, modifier = Modifier.width(84.dp))
                        Text(v, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The Devices page's Featured block: a sideways row of wide device cards. */
@Composable
private fun FeaturedDevices(items: List<Handheld>, catalog: games.androidports.core.Catalog, reportCounts: Map<String, Int>, onOpen: (String) -> Unit) {
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FeaturedTitle(modifier = Modifier.padding(start = 4.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items.size) { i ->
                val h = items[i]
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier.width(300.dp).onFocusChanged { focused = it.isFocused }.focusBorder(focused, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(SitePink.copy(alpha = 0.16f), SitePurple.copy(alpha = 0.14f))))
                        .border(1.dp, Brush.linearGradient(listOf(SitePink.copy(alpha = 0.5f), SitePurple.copy(alpha = 0.3f))), RoundedCornerShape(16.dp))
                        .clickable { onOpen(h.id) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DevicePicture(h, catalog.imageUrl(h.hero ?: h.images.firstOrNull()), reportCounts[h.id] ?: 0, Modifier.width(120.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(10.dp)), 4, showStaffPick = false)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        BrandAndModel(h, 14)
                        h.chipsets.firstOrNull()?.name?.let { ChipLine(it, 11) }
                        h.performance?.let { Tag(it) }
                    }
                }
            }
        }
    }
}

/** [sort] decides the extra line: price and coupon when sorted by price, the release date when sorted by released. */
@Composable
fun HandheldCard(h: Handheld, imageUrl: String?, onClick: () -> Unit, modifier: Modifier = Modifier, reports: Int = 0, dense: Boolean = false, sort: HandheldSort? = null, showStaffPick: Boolean = true, plainBrand: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused)
            .clip(CardShape)
            .background(CardBg)
            .clickable(onClick = onClick),
    ) {
        DevicePicture(h, imageUrl, reports, Modifier.fillMaxWidth().aspectRatio(4f / 3f), 8, showStaffPick)
        Column(Modifier.padding(if (dense) 7.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BrandAndModel(h, if (dense) 12 else 15, gradient = !plainBrand)
            SpecLines(h, if (dense) 10 else 12)
            FeatureTags(h, if (dense) 2 else 3)
            if (sort == HandheldSort.Price) PriceLine(h, if (dense) 10 else 11)
            if (sort == HandheldSort.Released) ReleasedLine(h, if (dense) 10 else 11, short = true)
        }
    }
}

/** Processor name with a small chip icon in front of it. */
@Composable
fun ChipLine(name: String, fontSize: Int, modifier: Modifier = Modifier) = SpecLine(ApIcons.Chip, name, fontSize, modifier)

/** A muted icon-plus-text line. */
@Composable
fun SpecLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, fontSize: Int, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, tint = Muted, modifier = Modifier.size((fontSize + 1).dp))
        Text(text, fontSize = fontSize.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The model name without the brand in front ("Retroid Pocket 6" -> "Pocket 6"), falling back to the full name. */
fun Handheld.modelName(): String {
    val brand = company?.trim().orEmpty()
    val m = model?.trim()?.takeIf { it.isNotEmpty() }
    val base = m ?: name
    return if (brand.isNotEmpty() && base.startsWith(brand, ignoreCase = true)) base.drop(brand.length).trim().ifEmpty { base } else base
}

/** Brand in the pink/purple gradient, the model name underneath, both at the same size. */
@Composable
fun BrandAndModel(h: Handheld, fontSize: Int, gradient: Boolean = true) {
    Column {
        h.company?.let {
            Text(
                it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = if (gradient) androidx.compose.ui.text.TextStyle(brush = TitleBrush, fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold)
                else androidx.compose.ui.text.TextStyle(fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold),
            )
        }
        Text(h.modelName(), fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = (fontSize + 3).sp)
    }
}
