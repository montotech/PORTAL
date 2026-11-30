package games.androidports.app.ui

import games.androidports.app.StickNoRefresh

import androidx.compose.ui.input.nestedscroll.nestedScroll

import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import games.androidports.core.SYSTEM_READY_TO_RUN
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.UiState
import games.androidports.app.ViewMode
import games.androidports.core.Catalog
import games.androidports.core.Game
import games.androidports.core.GameFilter
import games.androidports.core.GameSort
import games.androidports.core.filtered
import games.androidports.core.optionCounts
import games.androidports.core.systemCounts
import games.androidports.core.platformFacts
import games.androidports.core.platformGroups
import games.androidports.core.prettyLabel
import games.androidports.core.toggle
import kotlinx.coroutines.launch

private val CONTROLLER_ORDER = listOf("Full Controller Support", "Requires Controller", "Mouse & Keyboard", "Touch Only")
private val DUAL_SCREEN_ORDER = listOf("Yes", "Yes (Requires Mod)", "No")
private val TAG_ORDER = listOf("AI Used", "No Gen AI", "Beta", "Alpha", "Subscription Required")
private val METHOD_ORDER = listOf("Native Port", "Native Android Port", "Recompilation", "Decompilation", "Engine Recreation", "Reimplementation", "Wrapper", "Emulation")

private fun List<Pair<String, Int>>.inOrder(order: List<String>): List<String> {
    val names = map { it.first }
    return order.filter { it in names } + names.filter { it !in order }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    state: UiState,
    gridState: LazyGridState,
    searchFocus: FocusRequester,
    focusedGameId: String?,
    onFilter: ((GameFilter) -> GameFilter) -> Unit,
    onToggleSaved: (String) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onOpen: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
) {
    val catalog = state.catalog ?: return
    val filter = state.filter
    val listView = state.settings.gamesView == ViewMode.List
    val games = remember(catalog, filter) { catalog.games.filtered(filter) }
    val systems = remember(catalog) { catalog.games.systemCounts() }
    val width = LocalConfiguration.current.screenWidthDp
    val compact = width < 600
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    val searchContext = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // Any change to search, sort or filters starts the list back at the top (see the swap below).
    val change: ((GameFilter) -> GameFilter) -> Unit = { t -> onFilter(t) }

    Column(modifier.fillMaxSize()) {
        val search: @Composable (Modifier) -> Unit = { m ->
            SearchBar(
                filter.query, { q -> change { it.copy(query = q) } }, if (compact) "Search games" else "Search games, developers, platforms", m, searchFocus,
                onFocusChange = { f -> searchActive = f; if (!f) RecentSearches.add(searchContext, "games", filter.query) },
                onSearch = { RecentSearches.add(searchContext, "games", filter.query) },
                activateOnSignal = true,
            )
        }
        val sortControl: @Composable (Boolean) -> Unit = { c ->
            SortControl(
                options = GameSort.entries, selected = filter.sort, label = { it.label }, descending = filter.descending(),
                onSelect = { s -> change { it.copy(sort = s, sortReversed = false) } },
                onToggleDirection = { change { it.copy(sortReversed = !it.sortReversed) } },
                compact = c,
            )
        }
        ToolbarRow(
            search = search,
            sort = { c -> sortControl(c) },
            view = state.settings.gamesView,
            onView = onViewMode,
            filterCount = filter.activeCount(),
            onFilters = { showFilters = true },
            query = filter.query,
            placeholder = "Search games",
        )
        RecentSearchStrip("games", searchActive, filter.query, { q -> change { it.copy(query = q) } })
        // ---- Tab rail (styled like the dock): All Games, Ready To Run, Requires Game Files, Systems. Tapping Systems slides
        // the first three away to the left and opens the system tabs to the right; the back arrow returns to Requires Game Files.
        var systemsMode by rememberSaveable { mutableStateOf(filter.systems.isNotEmpty()) }
        val inSystems = systemsMode || filter.systems.size == 1
        val labels = listOf("All Games", "Ready To Run", "Requires Game Files", if (inSystems) "All Systems" else "Systems") +
            systems.map { (p, n) -> "${systemLabel(p)} ($n)" }
        val selected = when {
            inSystems && filter.systems.size == 1 -> systems.indexOfFirst { it.first in filter.systems }.let { if (it >= 0) it + 4 else -1 }
            inSystems && filter.systems.isEmpty() && filter.requiresFilesOnly -> 3
            inSystems -> -1
            filter.readyToRunOnly -> 1
            filter.requiresFilesOnly && filter.systems.isEmpty() -> 2
            filter.systems.isEmpty() -> 0
            else -> -1
        }
        val tabIndex = maxOf(selected, 0)
        // Tabs in order: All Games, Ready To Run, Requires Game Files, All Systems, then each system.
        val pickTab: (Int) -> Unit = { i ->
            onFocusedGame(null)
            when (i) {
                0 -> { systemsMode = false; change { it.copy(readyToRunOnly = false, requiresFilesOnly = false, systems = emptySet()) } }
                1 -> { systemsMode = false; change { it.copy(readyToRunOnly = true, requiresFilesOnly = false, systems = emptySet()) } }
                2 -> { systemsMode = false; change { it.copy(readyToRunOnly = false, requiresFilesOnly = true, systems = emptySet()) } }
                3 -> { systemsMode = true; change { it.copy(readyToRunOnly = false, requiresFilesOnly = true, systems = emptySet()) } }
                else -> { systemsMode = true; change { it.copy(readyToRunOnly = false, requiresFilesOnly = true, systems = setOf(systems[i - 4].first)) } }
            }
        }
        SwipeTabsHandler { dir ->
            val target = tabIndex + dir
            if (target < 0 || target > labels.lastIndex) false else { pickTab(target); true }
        }
        val railScroll = rememberScrollState()
        var railFocusNonce by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val padConnected = LocalGamepadConnected.current
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = inSystems,
                enter = androidx.compose.animation.expandHorizontally(tween(300)) + androidx.compose.animation.fadeIn(tween(220)),
                exit = androidx.compose.animation.shrinkHorizontally(tween(300)) + androidx.compose.animation.fadeOut(tween(160)),
            ) {
                // Back lands on Requires Game Files: the same games as All Systems, without the system tabs.
                // With a controller, the highlight moves straight onto Requires Game Files (instead of staying where the
                // back button was, on nothing, until the tabs finish moving).
                IconPill(Icons.Filled.ArrowBack, "Back", { pickTab(2); if (padConnected) railFocusNonce++ }, size = 36.dp)
            }
            // Each system tab gets a soft gradient in that platform's colour; the other tabs keep the site's pink-purple.
            // All Games / All Systems: purple to pink. Ready To Run: the green of its chip. Requires Game Files: the
            // site's pink-purple. Each system: a gradient in that platform's colour.
            val (c1, c2) = when {
                selected >= 4 -> systems.getOrNull(selected - 4)?.first?.let { systemTint(it) }
                    ?.let { it to androidx.compose.ui.graphics.lerp(it, Color.Black, 0.3f) } ?: (Color(0xFFE040A8) to Color(0xFFA64DF0))
                // All Games / All Systems: the app's own pink-to-purple (the same as the buttons and dock).
                selected == 0 || selected == 3 -> Color(0xFFE040A8) to Color(0xFF8B3DFF)
                selected == 1 -> Color(0xFF15803D) to Color(0xFF0A5C3A)
                else -> Color(0xFFE040A8) to Color(0xFFA64DF0)
            }
            val t1 by androidx.compose.animation.animateColorAsState(c1, label = "sysTint1")
            val t2 by androidx.compose.animation.animateColorAsState(c2, label = "sysTint2")
            RailTabs(
                labels = labels,
                selected = selected,
                indicator = Brush.horizontalGradient(listOf(t1, t2)),
                scroll = railScroll,
                visible = { i -> if (inSystems) i >= 3 else i <= 3 },
                onPick = pickTab,
                focusSelected = railFocusNonce,
            )
        }
        RegisterTabStrip(TabStrip(labels, selected, pickTab) { i -> if (inSystems) i >= 3 else i <= 3 })
        state.syncError?.let {
            Text(it, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (games.isEmpty()) {
            Text("No games match your filters.", color = Muted, modifier = Modifier.padding(16.dp))
        }
        // The grid swaps to a new list only once it's back at the top and hidden, so changing tabs never flashes
        // the new games at the old scroll position (or the old games sliding in). Tab changes then slide in.
        val slide = remember { Animatable(0f) }
        var shown by remember { mutableStateOf(games) }
        var lastTab by remember { mutableStateOf(tabIndex) }
        LaunchedEffect(games) {
            if (games === shown) return@LaunchedEffect
            val d = if (tabIndex == lastTab) 0f else if (tabIndex > lastTab) 1f else -1f
            lastTab = tabIndex
            // A full slide, no fading: the old games slide off one side, the new ones slide in from the other (the same
            // single grid, so it costs no more than before).
            if (d != 0f) slide.animateTo(-d, tween(170, easing = androidx.compose.animation.core.FastOutLinearInEasing))
            // Asked for together with the new list, so the grid lands at the top of it (a plain scroll first would be
            // undone: the grid keeps whichever game was at the top in view, wherever it moved to in the new order).
            gridState.requestScrollToItem(0)
            shown = games
            // Make sure it really lands at the top once the new list is laid out (a new sort can otherwise keep the
            // grid on whichever game was in view).
            androidx.compose.runtime.withFrameNanos { }
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) gridState.scrollToItem(0)
            if (d != 0f) {
                slide.snapTo(d)
                slide.animateTo(0f, tween(260, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            }
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = state.syncing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f),
        ) {
            GameGrid(
                shown, catalog, state.favorites, gridState, listView, onOpen, onFocusedGame, onToggleSaved,
                Modifier.fillMaxSize().nestedScroll(StickNoRefresh).graphicsLayer {
                    translationX = slide.value * size.width
                },
                minCell = state.settings.gridSize.minCellDp.dp,
                installed = state.settings.installed.keys,
                footer = { RecentHandRail(catalog, Modifier.padding(top = 12.dp)) },
            )
        }
    }

    if (showFilters) {
        val opts = remember(catalog) { GameOptions.from(catalog) }
        fun chips(title: String, options: List<String>, selected: Set<String>, update: (GameFilter, Set<String>) -> GameFilter, label: (String) -> String = ::prettyLabel) =
            FilterGroup.Chips(title, options, selected, { v -> change { f -> update(f, selected.toggle(v)) } }, label)
        FilterDialog(
            title = "Filters",
            // The first four are always shown; the rest sit under More Filters.
            keyCount = 4,
            groups = listOf(
                chips("Type", opts.types, filter.types, { f, s -> f.copy(types = s) }),
                chips("Controller", opts.controllers, filter.controllers, { f, s -> f.copy(controllers = s) }),
                chips("Dual Screen", opts.dualScreen, filter.dualScreen, { f, s -> f.copy(dualScreen = s) }),
                FilterGroup.Chips("Systems", opts.systems, filter.systems, { v -> change { f -> f.copy(systems = filter.systems.toggle(v)) } }, ::systemLabel, dropdown = true),
                chips("Genres", opts.genres, filter.genres, { f, s -> f.copy(genres = s) }),
                chips("Method", opts.methods, filter.methods, { f, s -> f.copy(methods = s) }),
                chips("Perspective", opts.perspectives, filter.perspectives, { f, s -> f.copy(perspectives = s) }),
                chips("Other", opts.tags, filter.tags, { f, s -> f.copy(tags = s) }),
            ),
            resultText = "Show ${games.size} games",
            onClear = { change { it.cleared() } },
            onDismiss = { showFilters = false },
        )
    }
}

/** The website's filter options, built from whatever the catalog contains. */
private class GameOptions(
    val systems: List<String>,
    val genres: List<String>,
    val perspectives: List<String>,
    val themes: List<String>,
    val types: List<String>,
    val methods: List<String>,
    val controllers: List<String>,
    val dualScreen: List<String>,
    val tags: List<String>,
) {
    companion object {
        fun from(c: Catalog): GameOptions {
            val g = c.games
            return GameOptions(
                systems = g.systemCounts().map { it.first },
                genres = g.optionCounts { it.genres }.map { it.first }.sortedBy { prettyLabel(it) },
                perspectives = g.optionCounts { it.perspectives }.map { it.first },
                themes = g.optionCounts { it.themes }.map { it.first }.sortedBy { prettyLabel(it) },
                types = g.optionCounts { listOfNotNull(it.port.type) }.map { it.first },
                methods = g.optionCounts { it.port.methods }.inOrder(METHOD_ORDER),
                controllers = g.optionCounts { it.port.controllerSupport }.inOrder(CONTROLLER_ORDER),
                dualScreen = g.optionCounts { listOfNotNull(it.port.dualScreen) }.inOrder(DUAL_SCREEN_ORDER),
                tags = g.optionCounts { it.badges }.inOrder(TAG_ORDER),
            )
        }
    }
}


/** Short display names for Game Files Systems ("PC (Microsoft Windows)" -> "PC"). */
/** A recognisable colour per platform for the Games page's system tabs; unknown systems get a steady muted hue. */
fun systemTint(system: String): Color {
    val s = system.lowercase()
    return when {
        "xbox" in s -> Color(0xFF2FA84F)
        "gamecube" in s || "game cube" in s -> Color(0xFF7A5CD6)
        "wii u" in s -> Color(0xFF1FA3C9)
        "wii" in s -> Color(0xFF3DB8E8)
        "switch" in s -> Color(0xFFE5404A)
        "3ds" in s || "nintendo ds" in s || s == "ds" -> Color(0xFFD9505E)
        "64" in s -> Color(0xFFF2C230)
        "advance" in s || "gba" in s -> Color(0xFF8A5CF0)
        "color" in s || "colour" in s || "gbc" in s -> Color(0xFF14B8A6)
        "game boy" in s || "gameboy" in s -> Color(0xFF6FAE2E)
        "snes" in s || "super nintendo" in s -> Color(0xFF8F7FD1)
        "nes" in s || "nintendo" in s -> Color(0xFFCC4B4B)
        "psp" in s || "vita" in s -> Color(0xFF4A6FD1)
        "playstation" in s || s.startsWith("ps") -> Color(0xFFEC4899)
        "dreamcast" in s -> Color(0xFFF08A24)
        "saturn" in s -> Color(0xFF5568B8)
        "sega" in s || "genesis" in s || "mega drive" in s -> Color(0xFF2B6CC4)
        "neo geo" in s || "arcade" in s -> Color(0xFFD69A2A)
        "ios" in s || "iphone" in s || "ipad" in s -> Color(0xFF38BDF8)
        "android" in s -> Color(0xFF3DDC84)
        "legacy" in s || "mobile" in s || "j2me" in s || "java" in s -> Color(0xFFB08A5A)
        s.startsWith("pc") || "windows" in s || "dos" in s -> Color(0xFF4F87B8)
        "mac" in s -> Color(0xFF8A8F99)
        "linux" in s -> Color(0xFFC9A227)
        else -> Color.hsv(((s.hashCode() and 0x7fffffff) % 360).toFloat(), 0.5f, 0.78f)
    }
}

fun systemLabel(s: String): String = when {
    s.startsWith("PC", ignoreCase = true) -> "PC"
    else -> prettyLabel(s)
}
