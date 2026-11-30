package games.androidports.app.ui

import games.androidports.app.Potato
import androidx.compose.ui.focus.focusRequester

import kotlinx.coroutines.launch

import androidx.compose.runtime.rememberCoroutineScope

import games.androidports.app.StickNoRefresh

import androidx.compose.ui.input.nestedscroll.nestedScroll

import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import coil.compose.AsyncImage
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import games.androidports.core.bestCompatibility
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.UiState
import games.androidports.core.Catalog
import games.androidports.core.Game
import kotlinx.coroutines.flow.first
import games.androidports.core.platformGroups
import games.androidports.core.GameFilter
import games.androidports.core.GameSort
import games.androidports.core.Handheld
import games.androidports.core.filtered
import games.androidports.core.reportsForDevice
import games.androidports.core.systems

/** Landing tab: a few curated rows built from the catalog. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState,
    onOpenGame: (String) -> Unit,
    onOpenHandheld: (String) -> Unit,
    onToggleSaved: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    onSeeGames: () -> Unit,
    onOpenTab: (MainTab) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val catalog = state.catalog ?: return
    val newest = remember(catalog) { catalog.games.filtered(GameFilter(sort = GameSort.Recent)).take(25) }
    val ready = remember(catalog) { catalog.games.filtered(GameFilter(readyToRunOnly = true, freeOnly = true, sort = GameSort.Popular)).take(25) }
    // Only games with at least one report, balancing how well they run against how many reports back that up.
    val topRated = remember(catalog) { catalog.bestCompatibility(25) }
    val staff = remember(catalog) {
        catalog.handhelds.filter { h -> h.flares.any { it.contains("staff pick", ignoreCase = true) } }
            .sortedByDescending { it.released ?: "" }.take(12)
    }
    val mostDownloaded = remember(catalog) {
        catalog.games.filter { !it.flags.delisted && it.stats.downloads > 0 }.sortedByDescending { it.stats.downloads }.take(25)
    }
    val updated = remember(catalog) { catalog.games.filtered(GameFilter(sort = GameSort.Updated)).filter { it.dates.lastRelease != null }.take(25) }
    val homeContext = androidx.compose.ui.platform.LocalContext.current
    val featured = remember(catalog) { featuredPorts(catalog, homeContext) }
    val installed = state.settings.installed.keys
    // For You: ports matching the systems, genres and perspectives picked under Your Interests.
    val favSystems = state.settings.favoriteSystems
    val favGenres = state.settings.favoriteGenres
    val favPersp = state.settings.favoritePerspectives
    val forYou = remember(catalog, favSystems, favGenres, favPersp, installed) {
        if (favSystems.isEmpty() && favGenres.isEmpty() && favPersp.isEmpty()) {
            // No interests picked yet: popular ports that run well (Great/Perfect reports first).
            val runsWell = catalog.reports.filter { it.rating == "Perfect" || it.rating == "Great" }.map { it.gameId }.toSet()
            catalog.games.asSequence().filter { !it.flags.delisted && it.id !in installed }
                .sortedWith(compareByDescending<Game> { it.id in runsWell }.thenByDescending { it.stats.downloads })
                .take(25).toList()
        } else catalog.games.asSequence()
            .filter { !it.flags.delisted && it.id !in installed }
            .map { g -> g to (2 * g.systems().count { it in favSystems } + g.genres.count { it in favGenres } + g.perspectives.count { it in favPersp }) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Game, Int>> { it.second }.thenByDescending { it.first.stats.downloads }.thenByDescending { it.first.stats.popularity })
            .map { it.first }.take(25).toList()
    }
    // "Hot": the (at most) 4 ports with the most downloads over the past week.
    val hot = remember(catalog) {
        catalog.games.filter { !it.flags.delisted && it.stats.downloadsWeek >= 3 }
            .sortedByDescending { it.stats.downloadsWeek }.take(4).map { it.id }.toSet()
    }
    val reportCounts = catalog.deviceReportCounts
    // Rail covers follow the Cover Size setting (and resize live behind the setup window).
    val cardWidth by androidx.compose.animation.core.animateDpAsState((state.settings.gridSize.minCellDp + 4).dp, label = "coverSize")
    val mostReported = remember(catalog) {
        catalog.handhelds.filter { (reportCounts[it.id] ?: 0) > 0 }.sortedByDescending { reportCounts[it.id] ?: 0 }.take(12)
    }

    val landscapeHome = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    // Pull down past the threshold to refresh the catalog.
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
    // Home is a plain scrolling column, not a lazy list: its ~10 rails are all built once when the page opens, so
    // scrolling up and down only moves pictures that are already drawn (the way the User and Play pages scroll),
    // instead of building a whole rail of cards each time one comes into view. Each rail stays lazy sideways.
    // Kept outside the page (HomeMemory), so going into a game or device and back lands where the user was.
    val homeScroll = HomeMemory.scroll
    val returning = remember { homeScroll.value > 0 }
    val fmt = remember { java.text.NumberFormat.getIntegerInstance() }
    val listScope = rememberCoroutineScope()
    val addedCaption = remember { { g: Game -> relativePhrase(g.dates.added)?.let { "Added " + it.replaceFirstChar { c -> c.lowercase() } } } }
    val downloadsCaption = remember { { g: Game -> val n = g.stats.downloads.toLong(); "${fmt.format(n)} download" + if (n == 1L) "" else "s" } }
    val updatedCaption = remember { { g: Game -> relativePhrase(g.dates.lastRelease)?.let { "Updated " + it.replaceFirstChar { c -> c.lowercase() } } } }
    // In the top bar (landscape, dock at the bottom) the title is registered here, outside the list, so scrolling
    // the list never takes it away.
    val titleInBar = LocalToolbarInTopBar.current
    if (titleInBar) HomeTitle(catalog)
    Column(
        Modifier.fillMaxSize().nestedScroll(StickNoRefresh).verticalScroll(homeScroll)
            .padding(top = 4.dp, bottom = DockClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // The wordmark and counts (a single compact line in landscape).
        // First visit after setup, the page builds itself: logo into focus, Featured from the right, then the rails rise
        // one after another (Intro.kt). Every later visit, these are plain.
        if (!titleInBar) Box(Modifier.introIn(IntroAt.TITLE, IntroMove.Focus, 600f)) { HomeTitle(catalog) }
        // Highlight landing on the carousel (coming back up the page): scroll to the very top so its FEATURED heading
        // shows too, not just the artwork.
        Box(Modifier.introIn(IntroAt.FEATURED, IntroMove.FromRight, 650f).onFocusChanged { if (it.hasFocus) listScope.launch { kotlinx.coroutines.delay(30); homeScroll.animateScrollTo(0) } }) {
            FeaturedCarousel(featured, catalog, state.favorites, onOpenGame, onToggleSaved, hot)
        }
        val railIn = { i: Int -> Modifier.introIn(IntroAt.RAILS + i * IntroAt.RAIL_STEP, IntroMove.Up) }
        val firstRail = if (forYou.isNotEmpty()) 1 else 0
        if (forYou.isNotEmpty()) Box(railIn(0)) {
            GameRowSection("For You", forYou, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot)
        }
        Box(railIn(firstRail)) {
            GameRowSection("Recently Added", newest, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot, caption = addedCaption)
        }
        Box(railIn(firstRail + 1)) {
            GameRowSection("Most Downloaded", mostDownloaded, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot, caption = downloadsCaption)
        }
        // The rails further down are built a moment later, so switching to Home stays quick; they're ready long before
        // they can be scrolled into view.
        // Coming back to a scrolled spot, they're built straight away instead, or the page would be too short to scroll
        // back to where the user was.
        Deferred(if (returning) 0 else 180, immediate = returning) {
            Column(railIn(firstRail + 2), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GameRowSection("Recently Updated", updated, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot, caption = updatedCaption)
                GameRowSection("Ready To Run", ready, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot)
                GameRowSection("Best Compatibility", topRated, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, cardWidth, installed, hot = hot)
                HandheldRow("Staff Pick Handhelds", staff, catalog, reportCounts, onOpenHandheld, showStaffPick = false)
                HandheldRow("Most Compatibility Reports", mostReported, catalog, reportCounts, onOpenHandheld)
                RecentHandRail(catalog)
            }
        }
    }
    }
}

/**
 * Top of Home: the small PORT/\\L wordmark over the catalog's counts (ports and compatibility reports),
 * with a line for anything new since the last visit.
 */
@Composable
private fun HomeTitle(catalog: Catalog) {
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val landscapeTitle = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val totals = remember(catalog) { HomeGreeting.totals(catalog) }
    val spaced = androidx.compose.ui.unit.TextUnit(0.12f, androidx.compose.ui.unit.TextUnitType.Em)
    // A new version of PORTAL itself: a badge on the right, across from the counts (nothing at all otherwise).
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { games.androidports.app.AppUpdate.checkIfStale(context) }
    val update = games.androidports.app.AppUpdate.available
    // Seen on Home: the Home tab's dot goes away (this badge stays until PORTAL is updated).
    androidx.compose.runtime.LaunchedEffect(update?.tag) { games.androidports.app.AppUpdate.markSeen(context) }
    val line: @Composable (Modifier, Boolean) -> Unit = { m, spread ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PortalWordmark(22.sp)
            Text(totals.uppercase(), color = Muted, fontWeight = FontWeight.Normal, fontSize = 11.sp, letterSpacing = spaced, maxLines = 1,
                modifier = if (spread) Modifier.weight(1f, fill = true) else Modifier)
            if (update != null) AppUpdateBadge(update)
        }
    }
    // Landscape with the dock at the bottom: the logo and counts sit up in the top bar instead.
    if (LocalToolbarInTopBar.current) {
        TopBarContent { line(Modifier.padding(start = 8.dp), false) }
        return
    }
    if (landscapeTitle) {
        // Landscape: one compact line so the rails get the height.
        line(Modifier.fillMaxWidth().padding(start = if (wide) 64.dp else 16.dp, end = 16.dp, top = 2.dp), true)
        return
    }
    Column(
        Modifier.fillMaxWidth().padding(start = if (wide) 64.dp else 16.dp, end = 16.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // The wordmark is left out when it's already in the top bar (portrait, dock at the bottom).
        if (!LocalLogoInTopBar.current) PortalWordmark(32.sp)
        // H1: a quiet, spaced-out line under the logo, in the same light style; the PORTAL update badge across from it.
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                totals.uppercase(), color = Muted, fontWeight = FontWeight.Normal, fontSize = 12.sp, letterSpacing = spaced,
                modifier = Modifier.weight(1f),
            )
            if (update != null) AppUpdateBadge(update)
        }
    }
}

/**
 * "Update PORTAL" badge on Home, shown only while a newer version of PORTAL is out. Tap it (or A on it) to download it
 * in the download manager; Android's installer then asks to update. While downloading it shows the progress.
 */
@Composable
private fun AppUpdateBadge(update: games.androidports.app.AppUpdate.Found) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val states by games.androidports.app.ApkInstaller.states.collectAsState()
    val st = states[games.androidports.app.AppUpdate.ID]
    val pill = RoundedCornerShape(50)
    val label = when (st) {
        is games.androidports.app.DownloadState.Running -> st.progress?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading…"
        is games.androidports.app.DownloadState.Ready -> "Install PORTAL ${update.version}"
        else -> "Update PORTAL ${update.version}"
    }
    Row(
        Modifier.clip(pill).background(ButtonBrush).padFocus(pill)
            .clickable { games.androidports.app.AppUpdate.start(context) }
            .padding(start = 9.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        androidx.compose.material3.Icon(ApIcons.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Where the highlighted cover sits across a Home rail (px from the rail's start), so up/down keeps the column. */
private object RailColumn { var x = -1f }

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun GameRowSection(
    title: String,
    games: List<Game>,
    catalog: Catalog,
    saved: Set<String>,
    onOpen: (String) -> Unit,
    onToggleSaved: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    cardWidth: androidx.compose.ui.unit.Dp = 124.dp,
    installed: Set<String> = emptySet(),
    hot: Set<String> = emptySet(),
    caption: ((Game) -> String?)? = null,
) {
    if (games.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(title, Modifier.padding(horizontal = 16.dp))
        val rowState = remember(title, HomeMemory.scroll) { HomeMemory.rail(title) }
        // New contents (after a refresh): jump back to the start so whatever's new is in view.
        val firstKeys = games.take(3).map { it.id }
        var seen by remember { mutableStateOf(firstKeys) }
        androidx.compose.runtime.LaunchedEffect(firstKeys) {
            if (firstKeys != seen) { seen = firstKeys; rowState.animateScrollToItem(0) }
        }
        // Coming down (or up) into the rail with a controller keeps the same column: it lands on the cover sitting where
        // the last highlighted cover was (across the screen), not whichever one the focus search picks.
        val requesters = remember { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
        val listScope = rememberCoroutineScope()
        LazyRow(
            modifier = Modifier.blocksPageSwipes()
                .focusProperties {
                    enter = { dir ->
                        if (dir == androidx.compose.ui.focus.FocusDirection.Down || dir == androidx.compose.ui.focus.FocusDirection.Up) {
                            val info = rowState.layoutInfo
                            // Covers wholly on screen (a cover half off the edge would scroll the rail).
                            val whole = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset - 4 && it.offset + it.size <= info.viewportEndOffset + 4 }
                                .ifEmpty { info.visibleItemsInfo }
                            val x = RailColumn.x
                            val target = (if (x >= 0f) whole.minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - x) } else whole.firstOrNull())?.index
                                ?: rowState.firstVisibleItemIndex
                            requesters[target] ?: androidx.compose.ui.focus.FocusRequester.Default
                        } else androidx.compose.ui.focus.FocusRequester.Default
                    }
                }
                .focusGroup(),
            state = rowState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(games, key = { _, g -> g.id }, contentType = { _, _ -> "card" }) { i, g ->
                val req = remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.DisposableEffect(i, req) { requesters[i] = req; onDispose { if (requesters[i] === req) requesters.remove(i) } }
                GameCard(
                    game = g,
                    imageUrl = catalog.imageUrl(g.cover),
                    saved = g.id in saved,
                    onToggleSaved = { onToggleSaved(g.id) },
                    onClick = { onOpen(g.id) },
                    onFocusChanged = { f ->
                        if (f) {
                            onFocusedGame(g.id)
                            // Where this cover sits across the rail, for the next rail up or down (read once the rail
                            // has scrolled it into view).
                            listScope.launch {
                                kotlinx.coroutines.delay(260)
                                rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }?.let { RailColumn.x = it.offset + it.size / 2f }
                            }
                            rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }?.let { RailColumn.x = it.offset + it.size / 2f }
                        }
                    },
                    modifier = Modifier.width(cardWidth).focusRequester(req),
                    installed = g.id in installed,
                    caption = caption?.invoke(g),
                    hot = g.id in hot,
                )
            }
        }
    }
}

@Composable
private fun HandheldRow(title: String, items: List<Handheld>, catalog: Catalog, reportCounts: Map<String, Int>, onOpen: (String) -> Unit, showStaffPick: Boolean = true) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title, Modifier.padding(horizontal = 16.dp))
        val rowState = remember(title, HomeMemory.scroll) { HomeMemory.rail(title) }
        val firstKeys = items.take(3).map { it.id }
        var seen by remember { mutableStateOf(firstKeys) }
        androidx.compose.runtime.LaunchedEffect(firstKeys) {
            if (firstKeys != seen) { seen = firstKeys; rowState.animateScrollToItem(0) }
        }
        LazyRow(modifier = Modifier.blocksPageSwipes(), state = rowState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.id }) { h ->
                HandheldCard(h, catalog.imageUrl(h.hero ?: h.images.firstOrNull()), { onOpen(h.id) }, Modifier.width(190.dp), reports = reportCounts[h.id] ?: 0, showStaffPick = showStaffPick, plainBrand = true)
            }
        }
    }
}

@Composable
private fun HomeStat(value: String, label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(LocalAp.current.tagBg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = color)
        Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
    }
}

/**
 * Six ports for the carousel, a new set every day, each spot with its own job:
 * 1. A port ticked "Featured" in Softr (they take turns, one a day).
 * 2–3. Trending: the most downloads in the last week, counted against the port's total, so a port that's suddenly
 *    popular beats one that's simply big.
 * 4–5. Fresh: added, or given a new release, lately (the boost fades over about two weeks).
 * 6. Hidden gem: rated highly (stars or compatibility reports) but not downloaded much yet.
 *
 * Within each spot the pick is a weighted draw from the top dozen (the higher the score, the likelier), seeded by the
 * date, and ports shown in the last 7 days sit out, so the row changes every day. A spot with nothing for it (no
 * updates this week) goes to the best of everything else. At most two from the same system, one per game, and no two
 * of a system side by side. The day's six are kept, so the row stays the same all day.
 */
private fun featuredPorts(catalog: Catalog, context: android.content.Context): List<Game> {
    val count = 6
    val today = java.time.LocalDate.now()
    val day = today.toEpochDay()
    val live = catalog.games.filter { !it.flags.delisted && (it.fanArt != null || it.screenshot != null || it.screenshots.isNotEmpty() || it.cover != null) }
    if (live.isEmpty()) return emptyList()
    val byId = live.associateBy { it.id }

    // What was shown on the last few days (this device), so the same ports don't come back straight away.
    val prefs = context.getSharedPreferences("featured", android.content.Context.MODE_PRIVATE)
    val history = prefs.all.mapNotNull { (k, v) -> k.removePrefix("d").toLongOrNull()?.let { it to (v as? String).orEmpty().split(',').filter(String::isNotBlank) } }.toMap()
    history[day]?.mapNotNull(byId::get)?.takeIf { it.size >= minOf(count, live.size) }?.let { return it }
    val cooldown = history.filterKeys { it in (day - 7) until day }.values.flatten().toSet()

    fun system(g: Game) = g.platformGroups().firstOrNull() ?: ""
    fun sameGame(g: Game) = g.igdbId?.trim()?.takeIf { it.isNotEmpty() } ?: g.id
    fun daysAgo(date: String?): Long? = date?.take(10)?.let { runCatching { day - java.time.LocalDate.parse(it).toEpochDay() }.getOrNull() }?.takeIf { it >= 0 }
    val reports = catalog.reports.groupBy { it.gameId }

    // ---- Scores.
    fun art(g: Game) = if (g.fanArt != null || g.screenshot != null || g.screenshots.isNotEmpty()) 1.15 else 1.0
    fun trending(g: Game): Double {
        val week = g.stats.downloadsWeek
        if (week <= 0.0) return 0.0
        return (kotlin.math.ln1p(week) + 1.5 * week / (g.stats.downloads + 5.0)) * art(g)
    }
    fun fresh(g: Game): Double {
        val added = daysAgo(g.dates.added)?.takeIf { it <= 30 }?.let { kotlin.math.exp(-it / 14.0) } ?: 0.0
        val updated = daysAgo(g.dates.lastRelease)?.takeIf { it <= 30 }?.let { 0.8 * kotlin.math.exp(-it / 14.0) } ?: 0.0
        return maxOf(added, updated) * art(g)
    }
    /** 0..1: stars pulled toward 3.5 by five imaginary middling ratings, and how well it runs for people. */
    fun quality(g: Game): Double {
        val stars = g.stats.communityRating?.let { r -> val n = g.stats.reviewCount; ((r * n + 3.5 * 5) / (n + 5) - 1.0) / 4.0 }
        val runs = reports[g.id]?.takeIf { it.isNotEmpty() }?.let { r -> games.androidports.core.compatScore(r.map { it.rating }).coerceAtMost(1.0) }
        return listOfNotNull(stars, runs).takeIf { it.isNotEmpty() }?.average() ?: 0.0
    }
    val maxDownloads = live.maxOf { it.stats.downloads }.coerceAtLeast(1.0)
    fun gem(g: Game): Double {
        val q = quality(g)
        if (q < 0.6) return 0.0
        val reach = kotlin.math.ln1p(g.stats.downloads) / kotlin.math.ln1p(maxDownloads)
        return (q - 0.6 * reach) * art(g)
    }
    fun overall(g: Game) = trending(g) / 4.0 + fresh(g) + quality(g)

    // ---- Picking.
    val out = ArrayList<Game>()
    val perSystem = HashMap<String, Int>()
    val gamesTaken = HashSet<String>()
    fun fits(g: Game, maxPerSystem: Int = 2) =
        out.size < count && g !in out && sameGame(g) !in gamesTaken && (perSystem[system(g)] ?: 0) < maxPerSystem
    fun take(g: Game) { out += g; gamesTaken += sameGame(g); perSystem[system(g)] = (perSystem[system(g)] ?: 0) + 1 }
    val rnd = java.util.Random(day * 7919 + 13)
    /** A weighted draw from the dozen best (by [score], above zero) that fit; ports on cooldown only if nothing else. */
    fun draw(score: (Game) -> Double, maxPerSystem: Int = 2): Boolean {
        fun pool(rested: Boolean) = live.asSequence()
            .filter { (!rested || it.id !in cooldown) && fits(it, maxPerSystem) }
            .map { it to score(it) }.filter { it.second > 0.0 }
            .sortedByDescending { it.second }.take(12).toList()
        val top = pool(true).ifEmpty { pool(false) }
        if (top.isEmpty()) return false
        val total = top.sumOf { it.second }
        var r = rnd.nextDouble() * total
        val pick = top.firstOrNull { (_, w) -> r -= w; r <= 0.0 }?.first ?: top.last().first
        take(pick)
        return true
    }

    // 1. Hand-picked in Softr: one a day, taking turns (cooldown doesn't apply: it's your pick).
    val picked = live.filter { it.flags.featured }.sortedBy { it.id }
    if (picked.isNotEmpty()) {
        val start = (day % picked.size).toInt()
        (picked.drop(start) + picked.take(start)).firstOrNull { fits(it) }?.let(::take)
    }
    // 2–6. Each spot, or the best of everything else when it has nothing.
    val spots: List<(Game) -> Double> = listOf(::trending, ::trending, ::fresh, ::fresh, ::gem)
    for (spot in spots) if (!draw(spot)) draw(::overall)
    // Still short (a small catalog): anything left, relaxing the per-system limit.
    while (out.size < minOf(count, live.size) && (draw({ overall(it) + 0.01 }) || draw({ overall(it) + 0.01 }, maxPerSystem = count))) Unit

    // No two of the same system side by side, where it can be helped.
    val ordered = ArrayList<Game>()
    val left = out.toMutableList()
    while (left.isNotEmpty()) {
        val prev = ordered.lastOrNull()?.let(::system)
        val next = left.firstOrNull { system(it) != prev } ?: left.first()
        ordered += next; left.remove(next)
    }
    // Remember today's six; forget anything over two weeks old.
    prefs.edit().apply {
        history.keys.filter { it < day - 14 }.forEach { remove("d$it") }
        putString("d$day", ordered.joinToString(",") { it.id })
    }.apply()
    return ordered
}

/**
 * The top of Home: big artwork cards for featured ports that move on by themselves every 12 seconds
 * (the timer restarts whenever you swipe), with dots showing where you are.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun FeaturedCarousel(games: List<Game>, catalog: Catalog, saved: Set<String>, onOpen: (String) -> Unit, onToggleSaved: (String) -> Unit, hot: Set<String> = emptySet()) {
    if (games.isEmpty()) return
    val n = games.size
    // Potato Mode, first time Home shows in this run: hold the other images back until the front picture is in (a few
    // seconds at most, in case it never arrives).
    // (Set right away, before the front picture's request can finish, so a picture already on the device can't come
    // in first and leave the others waiting the full few seconds.)
    if (Potato.on && !HomeImages.armed) { HomeImages.armed = true; Potato.imagesHeld = true }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!Potato.imagesHeld) return@LaunchedEffect
        kotlinx.coroutines.delay(8_000)
        Potato.imagesHeld = false
    }
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = if (n > 1) n * 500 else 0) { if (n > 1) n * 1000 else 1 }
    // 12 seconds per port; a thin line along the bottom of the card fills up until the next one.
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    // Which page the timer belongs to. A card only shows the ring once the timer has been reset for it, so a new card
    // never shows the last card's full ring for a frame before it starts over.
    var timerPage by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    // When a featured card holds the highlight and the carousel moves on by itself, the highlight moves with it.
    var carouselFocused by remember { mutableStateOf(false) }
    val cardFocus = remember { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
    // Behind the setup window Home is already built (just hidden), so the carousel waits: its timer only starts once
    // the first-time intro has played, and it starts from the first port.
    val introClock = LocalIntro.current
    if (n > 1 && introClock != null) androidx.compose.runtime.LaunchedEffect(Unit) {
        if (introClock() < 0f) {
            androidx.compose.runtime.snapshotFlow { introClock() }.first { it >= 0f }
            pager.scrollToPage(n * 500)
        }
    }
    // Potato Mode: a lighter version. Still 12 seconds per port, but no line filling up along the card (that redrew it
    // every frame), the next port's picture is fetched a few seconds before it's due (so it slides in ready, with no
    // blank card or stutter as it loads), and a slightly quicker slide.
    if (n > 1 && Potato.on) {
        val loaderContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(pager.settledPage) {
            if (introClock != null) androidx.compose.runtime.snapshotFlow { introClock() }.first { it >= INTRO_END_MS }
            val start = android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(8_000)
            val nextPage = pager.settledPage + 1
            featuredArtUrl(catalog, games[nextPage % n])?.let { u ->
                kotlinx.coroutines.withTimeoutOrNull(4_000) {
                    runCatching { coil.Coil.imageLoader(loaderContext).execute(potatoFeaturedRequest(loaderContext, u)) }
                }
            }
            kotlinx.coroutines.delay((12_000 - (android.os.SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
            if (!pager.isScrollInProgress) {
                pager.animateScrollToPage(nextPage, animationSpec = androidx.compose.animation.core.tween(450))
                if (carouselFocused) runCatching { cardFocus[nextPage]?.requestFocus() }
            }
        }
    }
    if (n > 1 && !Potato.on) {
        androidx.compose.runtime.LaunchedEffect(pager.settledPage) {
            progress.snapTo(0f)
            if (introClock != null) androidx.compose.runtime.snapshotFlow { introClock() }.first { it >= INTRO_END_MS }
            timerPage = pager.settledPage
            progress.animateTo(1f, androidx.compose.animation.core.tween(12_000, easing = androidx.compose.animation.core.LinearEasing))
            // Gone before the slide, so it doesn't sit full on the card that's leaving.
            timerPage = -1
            if (!pager.isScrollInProgress) {
                val next = pager.currentPage + 1
                pager.animateScrollToPage(next, animationSpec = androidx.compose.animation.core.tween(650))
                if (carouselFocused) runCatching { cardFocus[next]?.requestFocus() }
            }
        }
    }
    // LT/RT step through the featured ports while one has the highlight (like D-pad left/right).
    val carouselScope = rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(carouselFocused) {
        val h: (Int) -> Boolean = { d ->
            val next = pager.currentPage + d
            if (next in 0 until pager.pageCount) {
                carouselScope.launch {
                    pager.animateScrollToPage(next, animationSpec = androidx.compose.animation.core.tween(320))
                    runCatching { cardFocus[next]?.requestFocus() }
                }
                true
            } else false
        }
        if (carouselFocused) PageHints.trigger = h
        onDispose { if (PageHints.trigger === h) PageHints.trigger = null }
    }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val wide = config.screenWidthDp >= 600
    val landscape = config.screenWidthDp > config.screenHeightDp
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FeaturedTitle(modifier = Modifier.padding(horizontal = if (wide) 64.dp else 16.dp))
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = if (wide) 64.dp else 16.dp),
            pageSpacing = 10.dp,
            pageSize = if (landscape) androidx.compose.foundation.pager.PageSize.Fixed(400.dp) else androidx.compose.foundation.pager.PageSize.Fill,
            // Potato Mode: only the cards on screen load their pictures (the ones further along wait until they're near).
            beyondViewportPageCount = if (Potato.on) 0 else if (landscape) 3 else 1,
            // Coming into the carousel from above or below lands on the card in front, never one off to the side.
            modifier = Modifier.blocksPageSwipes().onFocusChanged { carouselFocused = it.hasFocus }
                .focusProperties { enter = { cardFocus[pager.currentPage] ?: androidx.compose.ui.focus.FocusRequester.Default } }
                .focusGroup(),
        ) { page ->
            val g = games[page % n]
            val off = kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val fr = remember(page) { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.DisposableEffect(page) { cardFocus[page] = fr; onDispose { if (cardFocus[page] === fr) cardFocus.remove(page) } }
            FeaturedCard(
                g, catalog, g.id in saved, { onOpen(g.id) }, { onToggleSaved(g.id) },
                compact = landscape,
                hot = g.id in hot,
                front = page == pager.currentPage,
                modifier = Modifier.focusRequester(fr).graphicsLayer {
                    val sc = 1f - 0.06f * off
                    scaleX = sc; scaleY = sc
                    alpha = 1f - 0.35f * off
                },
                progress = if (n > 1 && page == timerPage) { { progress.value } } else null,
            )
        }
        if (n > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                val cur = pager.currentPage % n
                games.indices.forEach { i ->
                    val w by androidx.compose.animation.core.animateDpAsState(if (i == cur) 18.dp else 6.dp, label = "dot")
                    Box(
                        Modifier.padding(horizontal = 3.dp).size(width = w, height = 6.dp).clip(RoundedCornerShape(50))
                            .background(if (i == cur) ButtonBrush else Brush.linearGradient(listOf(Muted.copy(alpha = 0.4f), Muted.copy(alpha = 0.4f)))),
                    )
                }
            }
        }
    }
}

/** A Featured card's picture: the original game's fan art, else its original screenshot, else the port's own screenshots, else the cover. */
private fun featuredArtUrl(catalog: Catalog, g: Game): String? = catalog.imageUrl(g.fanArt ?: g.screenshot ?: g.screenshots.firstOrNull() ?: g.cover)

/** The Featured picture as Potato Mode loads it (decoded small), so fetching it ahead lands in the same cache entry the card uses. */
private fun potatoFeaturedRequest(context: android.content.Context, url: String) =
    coil.request.ImageRequest.Builder(context).data(url).size(640, 360).precision(coil.size.Precision.INEXACT).build()

@Composable
private fun FeaturedCard(g: Game, catalog: Catalog, saved: Boolean, onClick: () -> Unit, onToggleSaved: () -> Unit, compact: Boolean = false, hot: Boolean = false, modifier: Modifier = Modifier, progress: (() -> Float)? = null, front: Boolean = true) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.fillMaxWidth().heightIn(max = if (compact) 210.dp else 260.dp).aspectRatio(if (compact) 1.9f else 16f / 9f)
            .onFocusChanged { focused = it.isFocused; FocusedGame.note(g.id, it.isFocused) }
            .focusBorder(focused, shape)
            .clip(shape)
            .background(CardBg)
            .clickable(onClick = onClick),
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val url = featuredArtUrl(catalog, g)
        val potato = Potato.on
        // Potato Mode: the cards beside the front one wait for its picture, then load too.
        val wait = potato && !front && Potato.imagesHeld
        val request = remember(url, potato, wait, front) {
            if (wait) null else coil.request.ImageRequest.Builder(context).data(url).apply {
                // Potato Mode: decoded small (a low-end screen shows it at a few hundred pixels anyway): the big
                // screenshot is shrunk while it's read, which is far quicker and lighter than decoding it in full.
                if (potato) size(640, 360).precision(coil.size.Precision.INEXACT)
            }.listener(
                // The front picture is in (or failed): everything else can load now.
                onSuccess = { _, _ -> if (front) Potato.imagesHeld = false },
                onError = { _, _ -> if (front) Potato.imagesHeld = false },
            ).build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0x33000000), 1f to Color(0xE6000000))))
        // Very subtle timer: a small ring in the bottom-right corner that fills up.
        if (progress != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(10.dp).size(11.dp)
                    .drawBehind {
                        // Fades in over the first second and a half instead of popping up at full strength.
                        val p = progress()
                        val fade = (p * 6.5f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                        if (fade <= 0.01f) return@drawBehind
                        val stroke = 1.8.dp.toPx()
                        val inset = stroke / 2f
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                        val tl = androidx.compose.ui.geometry.Offset(inset, inset)
                        drawArc(Color.White.copy(alpha = 0.22f * fade), 0f, 360f, false, tl, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                        drawArc(Color.White.copy(alpha = 0.85f * fade), -90f, 360f * p, false, tl, arcSize,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    },
            )
        }
        HeartButton(saved, onToggleSaved, Modifier.align(Alignment.TopEnd).padding(8.dp), size = 30.dp)
        if (hot) HotChip(Modifier.align(Alignment.TopStart).padding(10.dp))
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 28.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(64.dp).aspectRatio(3f / 4f).shadow(4.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(g.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                g.developer?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                statusLabel(g)?.let { (label, color) -> StatusPill(label, color, slot = "featured") }
            }
        }
    }
}

/**
 * Where Home was scrolled to (the page, and each rail sideways), kept while the app runs, so opening a game or device
 * and coming back returns to the same spot. Switching to Home from another tab starts at the top again ([reset]).
 */
object HomeMemory {
    var scroll by androidx.compose.runtime.mutableStateOf(androidx.compose.foundation.ScrollState(0))
        private set
    private val rails = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
    fun rail(title: String) = rails.getOrPut(title) { androidx.compose.foundation.lazy.LazyListState() }
    fun reset() {
        rails.clear()
        scroll = androidx.compose.foundation.ScrollState(0)
    }
}

/** Whether Home has already let its first Featured picture load ahead of everything else in this run. */
private object HomeImages {
    var armed = false
}
