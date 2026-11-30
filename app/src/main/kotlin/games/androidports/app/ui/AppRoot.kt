package games.androidports.app.ui

import games.androidports.app.saverTimeout
import games.androidports.app.saverStyle
import games.androidports.core.isPremium
import games.androidports.app.Potato
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.layout

import games.androidports.app.TurnipDrivers

import androidx.compose.material.icons.filled.Refresh

import androidx.compose.animation.animateContentSize

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged

import androidx.compose.ui.layout.onPlaced

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable

import games.androidports.app.suggestHandheld
import games.androidports.app.asHandheld
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.lerp
import games.androidports.app.Haptic
import games.androidports.app.Haptics
import games.androidports.app.LocalHaptics
import games.androidports.app.PadButton
import games.androidports.app.PadMap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import games.androidports.app.LocalPadMap
import games.androidports.app.PadAction
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.app.SubmissionClient
import games.androidports.app.UiState
import games.androidports.app.ViewMode
import games.androidports.app.Settings
import games.androidports.core.CompatFilter
import games.androidports.core.GameFilter
import games.androidports.core.HandheldFilter
import games.androidports.app.detectDevice

private const val SITE_URL = "https://www.androidports.games"

private enum class Overlay { Saved, Settings, Downloads }

/** Pages with a search field that the controller's Search button opens. */
private val SearchTabs = setOf(MainTab.Games, MainTab.Devices, MainTab.Compat)

private fun browsing0(tab: MainTab, gameId: String?, handheldId: String?, overlay: Overlay?) = gameId == null && handheldId == null && overlay == null

/** Controller buttons that must never fall through to Android's defaults (which "click" the focused item). */
private val StrayPadKeys = setOf(
    Key.ButtonX, Key.ButtonY, Key.ButtonThumbLeft, Key.ButtonThumbRight, Key.ButtonStart, Key.ButtonSelect, Key.ButtonMode,
    Key.ButtonC, Key.ButtonZ, Key.ButtonL1, Key.ButtonR1, Key.ButtonL2, Key.ButtonR2,
)

/** What the page area is showing; changing it triggers the page transition. */
private data class Screen(val tab: MainTab, val overlay: Overlay?, val gameId: String?, val handheldId: String?)

/**
 * Controller map:
 *   Defaults (all remappable in Settings): L1 / R1 previous / next tab, Y jump to search, X save the highlighted game
 *   D-pad move focus, A select, B back
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AppRoot(
    rawState: UiState,
    onFilter: ((GameFilter) -> GameFilter) -> Unit,
    onHandheldFilter: ((HandheldFilter) -> HandheldFilter) -> Unit,
    onCompatFilter: ((CompatFilter) -> CompatFilter) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSettings: ((Settings) -> Settings) -> Unit,
    onRefresh: () -> Unit,
    submissions: SubmissionClient,
    onResetAll: () -> Unit,
) {
    val context = LocalContext.current
    // Installed ports: the ones the user linked by hand, plus any the app spots by itself (re-checked each time the app
    // comes back to the foreground, in case something was installed or removed meanwhile).
    var scanTick by remember { mutableStateOf(0) }
    // (Checked against the whole catalog, premium ports included, so installed premium ports are always found.)
    // The catalog the last finished scan was for: until the first scan is done, ports the app found by itself are
    // missing from the installed list, and the update check must not take that as "uninstalled".
    var scannedFor by remember { mutableStateOf<games.androidports.core.Catalog?>(null) }
    val detected by androidx.compose.runtime.produceState(emptyMap<String, games.androidports.app.DetectedPort>(), rawState.catalog, scanTick, rawState.settings.rejectedMatches) {
        val c = rawState.catalog
        value = if (c == null) emptyMap() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { games.androidports.app.PortDetector.detect(context, c, rawState.settings.rejectedMatches) }.getOrDefault(emptyMap())
        }
        if (c != null) scannedFor = c
        // Ports linked by hand (or installed from here) stay linked in Settings even after the app is uninstalled, so
        // they kept showing in the Library with Play. On every scan (coming back to PORTAL after an uninstall
        // included), drop the links whose app is gone.
        val links = rawState.settings.installed
        val gone = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            links.filterValues { pkg ->
                runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isFailure
            }.keys
        }
        if (gone.isNotEmpty()) onSettings { st -> st.copy(installed = st.installed - gone) }
    }
    val manualInstalled = rawState.settings.installed
    // A package linked to one port (by hand, or by installing it here) isn't also shown as installed for another port
    // of the same game: only the version that's actually installed gets Play.
    val mergedInstalled = remember(detected, manualInstalled) {
        val taken = manualInstalled.values.toSet()
        detected.filterKeys { it !in manualInstalled }.filterValues { it.packageName !in taken }.mapValues { it.value.packageName } + manualInstalled
    }
    // A port installed from its page (or an update) is linked to that game right away.
    LaunchedEffect(Unit) {
        games.androidports.app.ApkInstaller.justInstalled.collect { (gid, pkg) ->
            if (rawState.settings.installed[gid] != pkg) onSettings { s -> s.copy(installed = s.installed + (gid to pkg)) }
            scanTick++
        }
    }
    // Name-matched guesses the user hasn't confirmed yet; their game pages ask "Is this right?".
    val guessedInstalls = remember(detected, manualInstalled) { detected.filter { !it.value.byId && it.key !in manualInstalled }.keys }
    // "Premium Ports" off: drop Premium (official) ports (and their reports) from the catalog every screen sees, except ports that
    // are installed: those always stay (Library tabs, their own pages), so an installed port never disappears.
    val visibleCatalog = remember(rawState.catalog, rawState.settings.showPremium, mergedInstalled) {
        val c = rawState.catalog
        if (c == null || rawState.settings.showPremium) c
        else {
            val games = c.games.filter { !it.isPremium || it.id in mergedInstalled }
            val ids = games.map { it.id }.toSet()
            c.copy(games = games, reports = c.reports.filter { it.gameId in ids })
        }
    }
    // Remembered: AppRoot recomposes for its own reasons too (every highlight move, tab change, scan), and building fresh
    // UiState/Settings copies each time handed every page a new object to compare for nothing.
    val state = remember(rawState, visibleCatalog, mergedInstalled) {
        rawState.copy(catalog = visibleCatalog, settings = rawState.settings.copy(installed = mergedInstalled))
    }
    // Keep the background update check's watch list in step with what's installed.
    LaunchedEffect(mergedInstalled, rawState.catalog, scannedFor) {
        val c = rawState.catalog ?: return@LaunchedEffect
        games.androidports.app.PortUpdates.load(context)
        // Wait for the installed-apps scan: before it, auto-found ports look uninstalled, and their saved updates were
        // being dropped on every restart (so the Library showed none until a pull-to-refresh).
        if (scannedFor !== c) return@LaunchedEffect
        games.androidports.app.PortUpdates.watch(context, mergedInstalled, c::game)
        // Look for port updates as the app opens (when the last look is over 30 minutes old), so the Library and the
        // dot on its tab show them without a pull-to-refresh.
        runCatching { games.androidports.app.PortUpdates.checkIfStale(context) }
    }
    val settings = state.settings
    // Downloads check that an update is the same app as the one installed for that game.
    LaunchedEffect(settings.installed) { games.androidports.app.ApkInstaller.linkedPackages = settings.installed }
    val pad = remember(settings.controls, settings.controllerStyle) { settings.padMap() }
    val haptics = remember { Haptics(context) }
    // Which vibration motors Android reports, noted once in the log (helps with handhelds where none is found).
    LaunchedEffect(haptics) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { haptics.logInventory() } }
    SideEffect { haptics.config = settings }
    val activity = remember(context) { context.findActivity() }
    // Reopened soon after leaving? Pick up where the user left off. After a long gap, start at Home.
    val resume = remember { loadResume(context) }
    var tab by rememberSaveable { mutableStateOf(resume.tab) }
    var overlay by rememberSaveable { mutableStateOf(resume.overlay) }
    var openGameId by rememberSaveable { mutableStateOf(resume.gameId) }
    var openHandheldId by rememberSaveable { mutableStateOf(resume.handheldId) }
    var focusedGameId by remember { mutableStateOf<String?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var reportGameId by rememberSaveable { mutableStateOf<String?>(null) }
    // Opened from an "update available" notification: go straight to the Library.
    val launchTab = games.androidports.app.LaunchRequest.tab
    LaunchedEffect(launchTab) {
        val t = launchTab?.let { n -> MainTab.entries.firstOrNull { it.name == n } } ?: return@LaunchedEffect
        tab = t; overlay = null; openGameId = null; openHandheldId = null
        games.androidports.app.LaunchRequest.tab = null
    }
    var showSuggest by remember { mutableStateOf(false) }
    // Dice history: every game the dice opened, so Undo can step back through them (and then to where the user was).
    val rolls = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var beforeRolls by remember { mutableStateOf<Triple<Overlay?, String?, String?>?>(null) }
    // Undo for the dice: back to the previous rolled game, or to where you were before rolling. (Top bar button, and
    // the controller's Search button on a rolled game's page.)
    val undoDice: () -> Unit = {
        haptics.perform(Haptic.Tick)
        rolls.removeLastOrNull()
        val prev = rolls.lastOrNull()
        if (prev != null) openGameId = prev
        else {
            // No earlier roll: go back to the page the user was on before the first roll.
            val (o, gId, hId) = beforeRolls ?: Triple(null, null, null)
            overlay = o; openGameId = gId; openHandheldId = hId
            beforeRolls = null
        }
    }

    LaunchedEffect(tab, overlay, openGameId, openHandheldId) { saveResume(context, tab, overlay, openGameId, openHandheldId) }
    // The launch page is read before settings have loaded, so it's mirrored where that early read can see it.
    LaunchedEffect(rawState.settings.launchPage) {
        context.getSharedPreferences("resume", Context.MODE_PRIVATE).edit().putString("launch", rawState.settings.launchPage).apply()
    }
    // A new version of PORTAL itself (quiet: a badge on Home and a dot on its tab, never a notification).
    LaunchedEffect(Unit) { games.androidports.app.AppUpdate.checkIfStale(context) }
    val appScope = rememberCoroutineScope()
    DisposableEffect(activity) {
        val owner = activity as? androidx.lifecycle.LifecycleOwner
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) saveResume(context, tab, overlay, openGameId, openHandheldId)
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                scanTick++; games.androidports.app.ApkInstaller.sweep(context)
                appScope.launch { games.androidports.app.AppUpdate.checkIfStale(context) }
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    val goTab: (MainTab) -> Unit = { t ->
        // Choosing Home from the dock starts it at the top; coming back from a game or device keeps its place.
        if (t == MainTab.Home) HomeMemory.reset()
        tab = t; openGameId = null; openHandheldId = null; overlay = null
        haptics.perform(Haptic.Tick)
        if (t != MainTab.Report) reportGameId = null
    }

    // First-time intro into Home ("Assemble", see Intro.kt): the clock sits below 0 while the setup window is open
    // (Home hidden behind it), runs once when setup is finished or skipped, and is already at the end on later launches.
    val welcome = remember { androidx.compose.animation.core.Animatable(INTRO_END_MS) }
    LaunchedEffect(rawState.settingsLoaded, settings.setupDone) {
        if (!rawState.settingsLoaded) return@LaunchedEffect
        if (!settings.setupDone) welcome.snapTo(-1f)
        else if (welcome.value < INTRO_END_MS) {
            welcome.snapTo(0f)
            welcome.animateTo(INTRO_END_MS, androidx.compose.animation.core.tween(INTRO_END_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    val introClock = remember { { welcome.value } }

    // The newest exact Turnip driver files for the driver tips (checked on GitHub at most once a day).
    LaunchedEffect(Unit) { TurnipDrivers.refresh(context) }

    // Every game opened on its own page goes to the front of Your Recent Hand.
    // Added to Your Recent Hand once the game page has slid fully in, so the rail doesn't shuffle mid-transition.
    LaunchedEffect(openGameId) {
        val id = openGameId ?: return@LaunchedEffect
        kotlinx.coroutines.delay(450)
        games.androidports.app.RecentHand.add(context, id)
    }

    // Leaving the rolled game any other way ends the dice history.
    LaunchedEffect(openGameId, overlay, openHandheldId, tab) {
        if (rolls.isNotEmpty() && openGameId != rolls.last()) { rolls.clear(); beforeRolls = null }
    }

    // The dice in the top bar, and the controller's Select button.
    val rollDice: () -> Unit = {
        state.catalog?.games?.filter { !it.flags.delisted && it.id != openGameId }?.randomOrNull()?.let { g ->
            if (rolls.isEmpty()) beforeRolls = Triple(overlay, openGameId, openHandheldId)
            rolls.add(g.id)
            openHandheldId = null
            openGameId = g.id
        }
    }

    val rootFocus = remember { FocusRequester() }
    val pageViewport = remember { RingViewportState() }
    val ring = remember { FocusRingState() }
    // Start's quick menu (bottom right, from the controller hint card).
    var quickMenu by remember { mutableStateOf(false) }
    // The Library port that had the highlight when the quick menu opened (the menu takes the highlight, so it's kept
    // here): the menu offers to uninstall it.
    var menuLibGame by remember { mutableStateOf<String?>(null) }
    // The port the quick menu's Uninstall asked about (its confirmation is up).
    var uninstallId by remember { mutableStateOf<String?>(null) }
    val triggerClock = remember { longArrayOf(0L) }
    // True while nothing on screen has focus yet (the root holds it), so the first D-pad / stick push starts navigating.
    var rootHasFocus by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    val gamesGrid = rememberLazyGridState()
    // The Devices page's scroll position too, kept while you visit a device or another page.
    val handheldsGrid = rememberLazyGridState()
    val savedGrid = rememberLazyGridState()

    // Y: the search field of the page you're on (Games, Devices, Compatibility). Elsewhere it does nothing.
    val searchHere = browsing0(tab, openGameId, openHandheldId, overlay) && tab in SearchTabs
    val startSearch: () -> Unit = {
        if (searchHere) { ToolbarSignals.requestExpand(); ToolbarSignals.activateSearch() }
    }
    // The controller should always be able to move: whenever input may have lost its place (a controller connected,
    // the screen was unlocked, the app came back), put focus back at the root if nothing holds it.
    LaunchedEffect(games.androidports.app.PadInput.wakeups) {
        if (!games.androidports.app.PadInput.uiHasFocus) runCatching { rootFocus.requestFocus() }
    }

    // Keep a focus target at the root so controller shortcuts work before the first D-pad move,
    // and after returning from a detail screen.
    // Changing page: the selector vanishes at once (no fading outline left behind on the old page) and the next D-pad
    // press starts on the new page.
    LaunchedEffect(tab, openGameId, openHandheldId, overlay) {
        ring.cut()
        runCatching { rootFocus.requestFocus() }
    }

    val detailOpen = openGameId != null || openHandheldId != null
    BackHandler(enabled = detailOpen || overlay != null) {
        when {
            openGameId != null -> openGameId = null
            openHandheldId != null -> openHandheldId = null
            else -> overlay = null
        }
    }


    val catalog = state.catalog
    // Device detection asks the GPU driver for its name, which can take a moment: do it off the main thread.
    // True once detection has had its go (it needs the catalog), so setup can say "Checking device…" until then.
    var detectDone by remember { mutableStateOf(false) }
    val detectedDevice by androidx.compose.runtime.produceState<games.androidports.app.DeviceProfile?>(null, catalog) {
        value = catalog?.let { c -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { context.detectDevice(c) }.getOrNull() } }
        if (catalog != null) detectDone = true
    }
    // ...but setup never waits on it for more than 8 seconds (no connection, so no catalog yet): after that it offers
    // the choices instead. A device found later still shows up as the suggestion.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(8_000)
        detectDone = true
    }
    // A handheld the user confirmed this phone is overrides what detection found.
    val device = remember(detectedDevice, settings.myDeviceId, catalog) {
        val d = detectedDevice
        val mine = settings.myDeviceId?.let { id -> catalog?.handheld(id) }
        when {
            d != null && mine != null -> d.asHandheld(mine)
            mine != null -> games.androidports.app.DeviceProfile(mine.name, mine, mine.chipsets.firstOrNull()?.name, null, mine.gpu)
            else -> d
        }
    }
    // Not recognised? Offer the catalog device that matches best, for the user to confirm (Report and User tabs).
    val deviceGuess = remember(detectedDevice, settings.myDeviceId, settings.notMyDevice, catalog) {
        val d = detectedDevice
        if (d == null || catalog == null || settings.myDeviceId != null) null
        else context.suggestHandheld(catalog, d, settings.notMyDevice)
    }
    val confirmDevice: (games.androidports.core.Handheld) -> Unit = { h -> onSettings { it.copy(myDeviceId = h.id) } }
    val rejectDevice: (games.androidports.core.Handheld) -> Unit = { h -> onSettings { it.copy(notMyDevice = it.notMyDevice + h.id) } }
    val browsing = !detailOpen && overlay == null
    // On a game page reached by the dice (with Undo showing): the controller's Search button undoes the roll.
    val undoHere = rolls.isNotEmpty() && openGameId != null
    // Where the bottom dock and the corner hint card / quick menu button sit, to keep the corner one clear of the dock.
    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var dockRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var cornerWidth by remember { mutableStateOf(0) }
    // X = Favorite (the Library's star) for installed ports: on their own page, or the one highlighted in the Library.
    /** The Library port whose card has the controller highlight (nothing open over the Library), or null. */
    val libraryGameHere: () -> String? = {
        if (openGameId == null && openHandheldId == null && overlay == null && tab == MainTab.Library && !quickMenu) LibraryFocus.id else null
    }
    /** Starts a Library port (its page opens instead if it can't be started). */
    val playLibraryGame: (String) -> Unit = { id ->
        val pkg = if (id.startsWith("app:")) id.removePrefix("app:") else settings.installed[id]
        if (pkg == null || !context.launchApp(pkg)) { if (!id.startsWith("app:")) openGameId = id }
    }
    /** Uninstall from the quick menu: PORTAL's own confirmation for a port; Android's uninstaller for an added app. */
    val uninstallLibraryGame: (String) -> Unit = { id ->
        if (id.startsWith("app:")) {
            runCatching {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:" + id.removePrefix("app:"))))
            }
        } else uninstallId = id
    }
    val favoriteTarget: () -> String? = {
        when {
            openGameId != null -> openGameId?.takeIf { it in settings.installed }
            openHandheldId == null && overlay == null && tab == MainTab.Library -> LibraryFocus.id
            else -> null
        }
    }
    // Art behind the UI: the highlighted (or open) game's first screenshot, faded into the gradient. Read through a
    // lambda so moving the highlight only redraws the background, not the whole app.
    // Only while the highlight is on a game card (not a device rail or anything else), and only on Home and Games.
    val bgGameId: () -> String? = { openGameId ?: if (browsing && (tab == MainTab.Games || tab == MainTab.Home)) FocusedGame.id else null }

    val swipeTabs = remember { SwipeTabs() }
    val gamepad by rememberGamepadConnected()
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    // Dock position follows the user's choice for this orientation (Settings → Dock): bottom upright, top sideways by
    // default. Upright and touch only, "bottom" is the thumb-reach bar with the page icons; otherwise the dock itself.
    val portrait = config.screenHeightDp > config.screenWidthDp
    val dockPref = if (portrait) settings.dockPortrait else settings.dockLandscape
    val touchBar = !gamepad && portrait && config.screenWidthDp < 600 && dockPref == games.androidports.app.DockPosition.Bottom
    val dockBottom = !touchBar && dockPref == games.androidports.app.DockPosition.Bottom
    val dockClearance = when {
        touchBar -> 100.dp
        // Landscape with the dock at the bottom: a little more, so the last row always clears the dock.
        dockBottom && !portrait -> 148.dp
        dockBottom -> 96.dp
        else -> 20.dp
    }
    // With the dock at the bottom, the highlighted item is scrolled up clear of it too.
    val bringSpec = remember(dockBottom || touchBar, dockClearance) { padBringIntoView(if (dockBottom || touchBar) dockClearance.value + 24f else 56f) }
    // Potato Mode: in effect when switched on, or on Auto for a low-powered device.
    val potato = if (!rawState.settingsLoaded) remember { games.androidports.app.Potato.startValue(context) } else when (settings.potatoMode) {
        games.androidports.app.PotatoMode.On -> true
        games.androidports.app.PotatoMode.Off -> false
        games.androidports.app.PotatoMode.Auto -> remember { games.androidports.app.Potato.lowPowered(context) }
    }
    androidx.compose.runtime.SideEffect { Potato.on = potato }
    LaunchedEffect(potato) { games.androidports.app.Potato.remember(context, potato) }
    // Second screen: on by default only where there is one; once the user flips the switch, their choice stays.
    val hasSecondScreen = remember {
        CompanionHost.available(generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull())
    }
    // Dual-screen handhelds: what the second screen shows (CompanionScreen.kt).
    androidx.compose.runtime.SideEffect {
        CompanionState.hasSecondScreen = hasSecondScreen
        CompanionState.catalog = state.catalog
        CompanionState.installed = settings.installed
        CompanionState.theme = settings.theme
        CompanionState.setupDone = settings.setupDone
        CompanionState.animatedBackground = settings.animatedBackground
        CompanionState.screensaver = settings.saverStyle(potato)
        CompanionState.timeoutMs = settings.saverTimeout(hasSecondScreen) * 1000L
        CompanionState.onOpenGame = { id -> openHandheldId = null; overlay = null; openGameId = id }
    }
    // The game to show there: the open game page, the game with the selector, or the Library's front cover (kept when
    // nothing is chosen).
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { openGameId ?: FocusedGame.id ?: LibraryFocus.id ?: (if (tab == MainTab.Library) LibraryFocus.last else null) }
            .collect { id -> if (id != null) CompanionState.gameId = id }
    }
    // The dock's page order (Settings > Navigate > Dock Order).
    androidx.compose.runtime.SideEffect { DockOrder.tabs = DockOrder.from(settings.dockOrder) }
    // The screensavers show the X button only while a controller is connected, in its own button style.
    androidx.compose.runtime.SideEffect {
        CompanionState.gamepad = gamepad; CompanionState.padStyle = pad.style
        CompanionState.padTone = settings.buttonTones[pad.style] ?: games.androidports.app.ButtonTone.Color
        Ultrawide.on = settings.ultrawide
    }
    val companionOn = settings.companionScreen ?: hasSecondScreen
    LaunchedEffect(companionOn) { CompanionHost.setEnabled(companionOn) }
    val toneMap = settings.buttonTones
    val buttonTones = remember(toneMap) { { st: games.androidports.app.ControllerStyle -> toneMap[st] ?: games.androidports.app.ButtonTone.Color } }
    CompositionLocalProvider(
        LocalPadMap provides pad, LocalHaptics provides haptics, LocalSwipeTabs provides swipeTabs,
        LocalButtonTones provides buttonTones,
        // With the dock at the bottom, lists leave room under their last row so nothing hides behind it.
        LocalDockClearance provides dockClearance,
        LocalGamepadConnected provides gamepad,
        LocalToolbarInTopBar provides (dockBottom && !portrait),
        LocalLogoInTopBar provides (portrait && (dockBottom || touchBar)),
        // Moving the highlight scrolls a little past the item (more below it), so it's never flush with the bottom.
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides bringSpec,
        LocalOpenGame provides { id: String -> openHandheldId = null; openGameId = id },
        LocalSaved provides remember(state.favorites, onToggleFavorite) { state.favorites to onToggleFavorite },
        LocalIntro provides introClock,
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                haptics.noteInput(e.nativeKeyEvent.deviceId)
                // The dock order editor has the controller to itself (the bumpers move pages there, not change pages).
                if (DockOrderEdit.open) return@onPreviewKeyEvent false
                val action = pad.actionFor(e.key)
                val down = e.type == KeyEventType.KeyDown
                // Library, with a port's card highlighted by the controller: A plays it and Y opens its page. Both the
                // press and the release are kept from the card (its own click opens the page).
                val libGame = if (gamepad) libraryGameHere() else null
                if (libGame != null) {
                    val confirmKey = action == PadAction.Confirm || e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (confirmKey) {
                        if (e.type == KeyEventType.KeyUp) { haptics.perform(Haptic.Tick); playLibraryGame(libGame) }
                        return@onPreviewKeyEvent true
                    }
                    if (action == PadAction.Search && !libGame.startsWith("app:")) {
                        if (down && e.nativeKeyEvent.repeatCount == 0) { haptics.perform(Haptic.Tick); openGameId = libGame }
                        return@onPreviewKeyEvent true
                    }
                }
                // A and B are "select" and "back" by default; when the user moves those jobs elsewhere, the old buttons go quiet
                // and the new ones are turned into the real thing.
                if (action == PadAction.Confirm && e.key != Key.ButtonA) {
                    if (down) activity?.let { a ->
                        a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_CENTER))
                        a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_CENTER))
                    }
                    return@onPreviewKeyEvent true
                }
                // Back on the controller goes back a step, but never closes the app: with nothing left to go back to, it
                // does nothing. (Left alone, Android turns an unused B press into the system Back, which exits.)
                if (action == PadAction.Back) {
                    if (down) {
                        // Typing in a search field: B just puts the keyboard away.
                        val closeKeyboard = TextEditing.exit
                        val d = (activity as? androidx.activity.ComponentActivity)?.onBackPressedDispatcher
                        when {
                            closeKeyboard != null -> closeKeyboard()
                            d?.hasEnabledCallbacks() == true -> d.onBackPressed()
                            // Nothing to go back to: B does nothing (it never closes the app; Home leaves it).
                            else -> Unit
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                // First D-pad (or stick) push with nothing focused: jump straight into the page instead of needing a
                // second press.
                val dir = e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                // After scrolling with the right stick the highlighted item may be off screen: start from the first item
                // that's in view instead of jumping back up to it.
                val scrolledAway = dir && games.androidports.app.PadInput.stickScrolled && run {
                    games.androidports.app.PadInput.stickScrolled = false
                    val area = pageViewport.coords?.takeIf { it.isAttached }?.boundsInRoot()
                    val t = ring.target
                    area != null && (t == null || t.bottom < area.top + t.height * 0.5f || t.top > area.bottom - t.height * 0.5f)
                }
                if (dir && (rootHasFocus || scrolledAway)) {
                    if (down) {
                        val area = pageViewport.coords?.takeIf { it.isAttached }?.boundsInRoot()
                        val moved = area != null && FocusTargets.focusFirstVisible(ring, area)
                        if (!moved) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Next)
                    }
                    return@onPreviewKeyEvent true
                }
                // A with nothing focused would otherwise "click" whatever Android picks (it could change the page).
                if (e.key == Key.ButtonA && rootHasFocus) return@onPreviewKeyEvent true
                // Checked after the two above, so a swapped layout (Nintendo: B selects, A goes back) still works.
                if (e.key == Key.ButtonA && pad.button(PadAction.Confirm) != PadButton.A) return@onPreviewKeyEvent true
                if (e.key == Key.ButtonB && pad.button(PadAction.Back) != PadButton.B) return@onPreviewKeyEvent true
                if (!down) return@onPreviewKeyEvent false
                // Holding a trigger repeats, but at a steady pace the page can keep up with.
                if ((action == PadAction.PrevSection || action == PadAction.NextSection) && e.nativeKeyEvent.repeatCount > 0 &&
                    android.os.SystemClock.uptimeMillis() - triggerClock[0] < 110) return@onPreviewKeyEvent true
                when (action) {
                    PadAction.PrevTab -> { val o = DockOrder.tabs; goTab(o[(tab.dockIndex + o.size - 1) % o.size]); true }
                    PadAction.NextTab -> { val o = DockOrder.tabs; goTab(o[(tab.dockIndex + 1) % o.size]); true }
                    // Triggers move through the current page's own tabs (All Games / Ready To Run / …, rating tabs, library views).
                    PadAction.PrevSection -> { triggerClock[0] = android.os.SystemClock.uptimeMillis(); if (PageHints.trigger?.invoke(-1) == true || (browsing && swipeTabs.handler?.invoke(-1) == true)) haptics.perform(Haptic.Tick); true }
                    PadAction.NextSection -> { triggerClock[0] = android.os.SystemClock.uptimeMillis(); if (PageHints.trigger?.invoke(1) == true || (browsing && swipeTabs.handler?.invoke(1) == true)) haptics.perform(Haptic.Tick); true }
                    // On a rolled game's page the Search button undoes the roll (shown as "Undo" in the corner hints).
                    PadAction.Search -> { if (undoHere) undoDice() else startSearch(); true }
                    // X: Favorite for installed ports (their page, or the Library), otherwise Save (the heart).
                    PadAction.Save -> {
                        val fav = favoriteTarget()
                        if (fav != null) toggleLibraryFavorite(context, haptics, fav)
                        else if (openHandheldId == null) (openGameId ?: FocusedGame.id)?.let { onToggleFavorite(it); haptics.perform(Haptic.Heart) }
                        true
                    }
                    PadAction.Random -> { haptics.perform(Haptic.Dice); rollDice(); true }
                    // The controller's Settings (Select) button opens the ⋮ menu (Saved Games, Submit Port, Settings).
                    PadAction.OpenSettings -> { TopBarMenu.open = !TopBarMenu.open; haptics.perform(Haptic.Tick); true }
                    // Refresh this page: the page's own pull-to-refresh if it has one (Play checks for port updates),
                    // otherwise the catalog.
                    PadAction.Refresh -> { haptics.perform(Haptic.Tick); onRefresh(); games.androidports.app.PadInput.pageRefresh?.invoke(); true }
                    PadAction.QuickMenu -> { haptics.perform(Haptic.Tick); if (!quickMenu) menuLibGame = libraryGameHere(); quickMenu = !quickMenu; true }
                    // Any other controller button does nothing here. Left unhandled, Android turns buttons like L3/R3 into
                    // a "click" on whatever has focus, which is how they ended up changing the page.
                    else -> e.key in StrayPadKeys
                }
            }
            // Every finger down, so the slim search/sort/filter rows can fold away when the user taps elsewhere.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) e.changes.firstOrNull()?.let { ToolbarSignals.onDown(it.position) }
                    }
                }
            }
            // Up/Down that nothing on the page used: move the highlight that way, and when there's nothing more to
            // highlight (text or pictures below the last button), keep scrolling the page instead.
            .onKeyEvent { e ->
                val dn = e.key == Key.DirectionDown
                if ((!dn && e.key != Key.DirectionUp) || rootHasFocus) return@onKeyEvent false
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent true
                val moved = focusManager.moveFocus(if (dn) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up)
                if (!moved) games.androidports.app.PadInput.scrollPage?.invoke((if (dn) 1 else -1) * 160 * android.content.res.Resources.getSystem().displayMetrics.density)
                true
            }
            .focusRequester(rootFocus)
            .onFocusChanged { rootHasFocus = it.isFocused; games.androidports.app.PadInput.uiHasFocus = it.hasFocus }
            .focusable(),
    ) {
    // Notch Correction (Settings): everything keeps clear of a notch or camera hole, wherever the screen says it is
    // (Android reports the cut-out for the current rotation, so it follows portrait and both landscapes).
    val notchPad = if (settings.notchCorrection) Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout) else Modifier
    FocusRingHost(Modifier.fillMaxSize().then(notchPad).onSizeChanged { rootSize = it }, state = ring) {
        // The backdrop is drawn into its own cached layer: while the page scrolls it holds still, so each frame reuses
        // the cached picture instead of repainting two full-screen gradients and the art.
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
            // Potato Mode: a simpler, slower-updating glow and no game art behind lists.
            AnimatedBackground(settings.animatedBackground, Modifier.fillMaxSize(), simple = potato)
            if (settings.backgroundArt && !potato && catalog != null) BackgroundArt(catalog, bgGameId)
        }

        when {
            catalog == null -> LoadingOrError(state, onRefresh)
            else -> {
                val inDetail = openGameId != null || openHandheldId != null || overlay != null
                Column(
                    Modifier.statusBarsPadding().graphicsLayer {
                        // Hidden while the setup window is open: just the animated background shows behind it. The
                        // pieces of Home then come in one by one (Intro.kt).
                        alpha = if (welcome.value < 0f) 0f else 1f
                    },
                ) {
                    // Ultrawide View: the whole top bar (dock, or the page's search row up there) drawn a size smaller,
                    // still across the full width, so the page gets the height back.
                    Box(Modifier.introIn(IntroAt.TOP_BAR, IntroMove.FromTop).then(if (settings.ultrawide) Modifier.scaledLayout(0.8f) else Modifier)) {
                    TopBar(
                        tab = tab,
                        onTab = goTab,
                        pad = pad,
                        haptics = haptics,
                        showBack = inDetail,
                                        syncing = state.syncing,
                        onBack = {
                            when {
                                openGameId != null -> openGameId = null
                                openHandheldId != null -> openHandheldId = null
                                else -> overlay = null
                            }
                        },
                        onAdd = { showSuggest = true },
                        onDice = rollDice,
                        canUndoDice = rolls.isNotEmpty(),
                        onUndoDice = undoDice,
                        onSettings = { openGameId = null; openHandheldId = null; overlay = Overlay.Settings },
                        onInfo = { showAbout = true },
                        showDock = !dockBottom && !touchBar,
                        showLogo = portrait && (dockBottom || touchBar),
                        catalog = catalog,
                        onDownloads = { openGameId = null; openHandheldId = null; overlay = Overlay.Downloads },
                        onSaved = { openGameId = null; openHandheldId = null; overlay = Overlay.Saved },
                        barWithBack = overlay != null && openGameId == null && openHandheldId == null,
                        onOpenGame = { openGameId = it },
                    )
                    }
                    // The page changes on the same frame as the tap: no waiting for the dock.
                    val screen = Screen(tab, overlay, openGameId, openHandheldId)
                    // Going into a game's or device's page and back: the page underneath comes back as it was (its
                    // scroll position and its rails' positions), and with a controller the selector returns to the
                    // card it was on, instead of the start of a rail or the top of the page.
                    val pageStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    val returnSpots = remember { HashMap<Screen, androidx.compose.ui.geometry.Rect>() }
                    val prevScreen = remember { arrayOfNulls<Screen>(1) }
                    val leaving = prevScreen[0]
                    fun Screen.isDetail() = gameId != null || handheldId != null
                    if (leaving != null && leaving != screen && screen.isDetail() && !leaving.isDetail()) {
                        // Noted right as the page changes, before the new page takes the selector.
                        FocusTargets.lastSpot?.let { returnSpots[leaving] = it }
                    }
                    prevScreen[0] = screen
                    LaunchedEffect(screen) {
                        // Leaving one tab for another (not for a game or device page): that tab starts fresh next time.
                        if (leaving != null && leaving != screen && !leaving.isDetail() && !screen.isDetail()) pageStates.removeState(leaving.toString())
                        val spot = returnSpots.remove(screen) ?: return@LaunchedEffect
                        if (!gamepad) return@LaunchedEffect
                        // After the page has slid back in and laid out (its scroll positions restored).
                        kotlinx.coroutines.delay(260)
                        FocusTargets.focusNearest(ring, spot)
                    }
                    // Sideways swipes: two fingers always change the main page; one finger moves a page's own tabs first
                    // (Games, Compatibility) and only changes the main page from their first/last tab. Detail pages keep
                    // one-finger swipes to themselves.
                    // Sideways swipes only move a page's own tabs (Games' systems, Compatibility's ratings) and never change
                    // the main page; Saved and Settings still go back with a left-to-right swipe.
                    val latestSwipe = androidx.compose.runtime.rememberUpdatedState { dir: Int, _: Int ->
                        when {
                            !detailOpen && overlay != null && dir == -1 -> { haptics.perform(Haptic.Tick); overlay = null }
                            !browsing -> Unit
                            swipeTabs.handler?.invoke(dir) == true -> haptics.perform(Haptic.Tick)
                            else -> Unit
                        }
                    }
                    LaunchedEffect(screen) {
                        BackgroundMotion.poke()
                        games.androidports.app.AppLog.i("Page", listOfNotNull(screen.tab.name, screen.overlay?.toString(), screen.gameId?.let { "game $it" }, screen.handheldId?.let { "device $it" }).joinToString(" › "))
                    }
                    AnimatedContent(
                        targetState = screen,
                        // Sideways swipes: two fingers always change the main page; one finger moves a page's own tabs first
                        // (Games, Compatibility) and only changes the main page from their first/last tab. Detail pages keep
                        // one-finger swipes to themselves.
                        modifier = Modifier.weight(1f)
                            // The page area: the selector stays inside it, never over the top bar.
                            .onPlaced { pageViewport.coords = it }
                            .nestedScroll(BackgroundMotion.scrollWatcher)
                            .pageSwipes(true) { dir, fingers -> latestSwipe.value(dir, fingers) },
                        transitionSpec = {
                            // Every page change slides. Going deeper (a game, device, Saved, Settings) comes in from the right and
                            // backing out returns to the left; switching tabs slides in the direction of the tab.
                            // Switching between ports of the same game (the toggle on a game page): no transition at all. Both
                            // pages share the same layout, so the content simply updates in place, with no dip or slide.
                            val vs = PageHints.versionSwitch
                            if (vs != null && initialState.gameId == vs.first && targetState.gameId == vs.second) {
                                return@AnimatedContent androidx.compose.animation.EnterTransition.None
                                    .togetherWith(androidx.compose.animation.ExitTransition.None)
                                    .using(androidx.compose.animation.SizeTransform(clip = false))
                            }
                            fun depth(x: Screen) = when { x.gameId != null || x.handheldId != null -> 2; x.overlay != null -> 1; else -> 0 }
                            val from = depth(initialState)
                            val to = depth(targetState)
                            val forward = when {
                                to != from -> to > from
                                to == 0 -> targetState.tab.dockIndex >= initialState.tab.dockIndex
                                else -> true
                            }
                            val d = if (forward) 1 else -1
                            // Short and decelerating, so the new page is mostly in place almost immediately.
                            val ease = androidx.compose.animation.core.LinearOutSlowInEasing
                            (slideInHorizontally(tween(200, easing = ease)) { w -> d * w / 3 } + fadeIn(tween(120)))
                                .togetherWith(slideOutHorizontally(tween(160)) { w -> -d * w / 5 } + fadeOut(tween(100)))
                                .using(androidx.compose.animation.SizeTransform(clip = false))
                        },
                        label = "page",
                        // Ports of the same game share one page: switching between them with the toggle updates it in
                        // place, keeping the scroll position, instead of swapping in a new page.
                        contentKey = { sc ->
                            // Same game = same IGDB id (a quick lookup, no search through the catalog).
                            val igdb = sc.gameId?.let(catalog::game)?.igdbId?.trim()?.takeIf { it.isNotEmpty() }
                            if (igdb != null) sc.copy(gameId = "igdb:$igdb") else sc
                        },
                    ) { scr ->
                    // The page sliding out is told so at once (its top-bar row gives way without waiting for the slide).
                    CompositionLocalProvider(LocalRingViewport provides pageViewport, LocalPageCurrent provides (scr == screen)) {
                    // Tabs and pages (not game or device pages) keep their remembered state while a game or device
                    // page is open over them.
                    val keepState: @Composable (@Composable () -> Unit) -> Unit = { body ->
                        if (scr.gameId == null && scr.handheldId == null) pageStates.SaveableStateProvider(scr.toString()) { body() } else body()
                    }
                    keepState {
                    when {
                        scr.gameId != null -> {
                            val game = catalog.game(scr.gameId!!)
                            if (game == null) {
                                // The game vanished from the catalog (e.g. after a sync): go back to the list.
                                LaunchedEffect(Unit) { openGameId = null }
                            } else {
                                GameDetailScreen(
                                    game = game,
                                    catalog = catalog,
                                    saved = game.id in state.favorites,
                                    installedPackage = settings.installed[game.id],
                                    installedAll = settings.installed,
                                    guessedInstall = game.id in guessedInstalls,
                                    onRejectGuess = { pkg -> onSettings { s -> s.copy(rejectedMatches = s.rejectedMatches + "${game.id}|$pkg") } },
                                    rejectedPackage = settings.rejectedMatches.firstOrNull { it.startsWith("${game.id}|") }?.substringAfter('|'),
                                    onUndoReject = { onSettings { s -> s.copy(rejectedMatches = s.rejectedMatches.filterNot { it.startsWith("${game.id}|") }.toSet()) } },
                                    device = device,
                                    onToggleSaved = { onToggleFavorite(game.id) },
                                    onLinkInstalled = { pkg -> onSettings { s -> s.copy(installed = if (pkg == null) s.installed - game.id else s.installed + (game.id to pkg)) } },
                                    onOpenHandheld = { id -> openGameId = null; openHandheldId = id },
                                    onReport = {
                                        reportGameId = game.id
                                        openGameId = null; overlay = null
                                        tab = MainTab.Report
                                    },
                                    onOpenGame = { id -> openGameId = id },
                                    onFilterGames = { change ->
                                        // A fresh filter (search text cleared too) with just the picked tag.
                                        onFilter { f -> change(GameFilter(sort = f.sort, sortReversed = f.sortReversed)) }
                                        openGameId = null; overlay = null
                                        tab = MainTab.Games
                                    },
                                    modifier = Modifier,
                                    refreshing = state.syncing,
                                    onRefresh = onRefresh,
                                )
                            }
                        }
                        scr.handheldId != null -> {
                            val handheld = catalog.handheld(scr.handheldId!!)
                            if (handheld == null) {
                                LaunchedEffect(Unit) { openHandheldId = null }
                            } else {
                                HandheldDetailScreen(
                                    handheld = handheld,
                                    catalog = catalog,
                                    onOpenGame = { id -> openHandheldId = null; openGameId = id },
                                    onFilterDevices = { change ->
                                        onHandheldFilter { f -> change(f.cleared()) }
                                        openHandheldId = null; overlay = null
                                        tab = MainTab.Devices
                                    },
                                    modifier = Modifier,
                                )
                            }
                        }
                        scr.overlay == Overlay.Saved -> FavoritesScreen(state, savedGrid, { openGameId = it }, { focusedGameId = it }, onToggleFavorite, onViewMode = { m -> onSettings { it.copy(gamesView = m) } })
                        scr.overlay == Overlay.Downloads -> DownloadsScreen(catalog)
                        scr.overlay == Overlay.Settings -> SettingsScreen(
                            settings = settings,
                            onChange = onSettings,
                            catalogVersion = catalog.version,
                            syncing = state.syncing,
                            onRefresh = onRefresh,
                            onResetAll = {
                                onResetAll()
                                tab = MainTab.Home; overlay = null; openGameId = null; openHandheldId = null
                            },
                            modifier = Modifier,
                        )
                        else -> when (scr.tab) {
                            MainTab.Home -> HomeScreen(
                                state, { openGameId = it }, { openHandheldId = it }, onToggleFavorite, { focusedGameId = it },
                                onSeeGames = { tab = MainTab.Games },
                                onRefresh = onRefresh,
                                onOpenTab = goTab,
                                modifier = Modifier,
                            )
                            MainTab.Games -> GamesScreen(
                                state, gamesGrid, searchFocus, null, onFilter, onToggleFavorite,
                                onViewMode = { m -> onSettings { it.copy(gamesView = m) } },
                                onOpen = { openGameId = it }, onFocusedGame = { focusedGameId = it },
                                modifier = Modifier,
                                onRefresh = onRefresh,
                            )
                            MainTab.Devices -> HandheldsScreen(
                                state, onHandheldFilter, { m -> onSettings { it.copy(handheldsView = m) } }, { openHandheldId = it },
                                modifier = Modifier,
                                gridState = handheldsGrid,
                            )
                            MainTab.Compat -> CompatScreen(
                                state, device, onCompatFilter, { m -> onSettings { it.copy(compatView = m) } }, onToggleFavorite,
                                onOpenGame = { openGameId = it },
                                onRefresh = onRefresh,
                                modifier = Modifier,
                            )
                            MainTab.Report -> ReportScreen(catalog, reportGameId, device, submissions, deviceGuess = deviceGuess, onConfirmDevice = confirmDevice, onRejectDevice = rejectDevice, installedPackages = settings.installed)
                            MainTab.Library -> LibraryScreen(
                                state,
                                onOpenGame = { openGameId = it },
                                onLibraryView = { v -> onSettings { it.copy(libraryView = v) } },
                                modifier = Modifier,
                                device = device,
                                onToggleSaved = onToggleFavorite,
                                onFocusedGame = { focusedGameId = it },
                                onCustomGames = { list -> onSettings { it.copy(customGames = list) } },
                            )
                            MainTab.User -> UserScreen(
                                state, device,
                                onOpenGame = { openGameId = it },
                                onOpenHandheld = { openHandheldId = it },
                                onOpenSaved = { overlay = Overlay.Saved },
                                onOpenSettings = { overlay = Overlay.Settings },
                                onToggleSaved = onToggleFavorite,
                                onFocusedGame = { focusedGameId = it },
                                onHideSuggested = { onSettings { it.copy(showSuggested = false) } },
                                onShowSuggested = { onSettings { it.copy(showSuggested = true) } },
                                onOpenLibrary = { goTab(MainTab.Library) },
                                onRefresh = onRefresh,
                                onOpenRunsWell = {
                                    onCompatFilter { f -> f.cleared().copy(ratings = setOf("Perfect", "Great"), matchMyDevice = true) }
                                    goTab(MainTab.Compat)
                                },
                                onInterests = { sys, gen, per -> onSettings { it.copy(favoriteSystems = sys, favoriteGenres = gen, favoritePerspectives = per) } },
                                onChooseDevice = { h -> onSettings { it.copy(myDeviceId = h?.id, notMyDevice = if (h != null) it.notMyDevice - h.id else it.notMyDevice) } },
                                deviceGuess = deviceGuess, onConfirmDevice = confirmDevice, onRejectDevice = rejectDevice,
                                modifier = Modifier,
                            )
                        }
                    }
                    } // keepState
                    }
                    }
                }
            }
        }

        // Touch-only, upright: bottom navigation bar with the page icons; always on screen.
        if (touchBar && catalog != null) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !UiFlags.filterOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                // Everything from the bar's top edge to the bottom of the screen belongs to the bar: a tap in the gap
                // below it (or beside it) picks the page icon above that spot, and never reaches the page underneath.
                Box(Modifier.fillMaxWidth().introIn(IntroAt.BOTTOM_DOCK, IntroMove.DockUp, 600f).dockTapCatcher(tab, goTab, sidePad = 16.dp)) {
                    BottomNavBar(
                        current = tab, onSelect = goTab,
                        modifier = Modifier.navigationBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                    )
                }
            }
        }

        // Dock at the bottom (Settings → Appearance): centred above the system navigation bar.
        // Kept in place (just hidden) when the dock is at the top, so moving it in Settings slides it down into place.
        if (catalog != null) {
            androidx.compose.animation.AnimatedVisibility(
                visible = dockBottom && !UiFlags.filterOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                // Landscape: the bottom dock is drawn a little bigger, and taps below (or beside) it are ignored as
                // accidental instead of reaching the page. The selector is never drawn over it.
                val big = !portrait
                Box(
                    Modifier.introIn(IntroAt.BOTTOM_DOCK, IntroMove.DockUp, 600f)
                        .then(if (big) Modifier.fillMaxWidth().swallowTaps() else Modifier)
                        .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    TopDock(tab, goTab, pad, (if (big) Modifier.scaledLayout(1.19f) else Modifier).coversFocusRing().onGloballyPositioned { dockRect = it.boundsInRoot() })
                }
            }
        }

        // The corner card / quick menu button: clear of the dock when it's at the bottom in portrait.
        // Landscape with the dock at the bottom: on shorter (narrower) screens the dock reaches the right corner, under the
        // corner card. Measured, not guessed: if they'd overlap, the corner card sits just above the dock instead.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val navBottom: Int = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(dens)
        val dockUnderCorner = !portrait && dockBottom && dockRect.width > 0f && cornerWidth > 0 &&
            dockRect.right > rootSize.width - with(dens) { 12.dp.toPx() } - cornerWidth - with(dens) { 8.dp.toPx() }
        val cornerBottom = when {
            portrait && (dockBottom || touchBar) -> 74.dp
            dockUnderCorner -> with(dens) { (rootSize.height.toFloat() - navBottom.toFloat() - dockRect.top).toDp() } + 8.dp
            else -> 10.dp
        }
        // The hint card is shorter than the round quick menu button, so in portrait it sits a little lower, closer to the dock.
        val hintBottom = if (portrait && (dockBottom || touchBar)) 66.dp else cornerBottom
        // With a controller: a small corner card with Save, Search (on pages that have a search field) and the Start
        // menu. Each can be tapped too.
        // The quick menu's Uninstall: the same confirmation as the Uninstall button on the port's page.
        uninstallId?.let { id ->
            val g = catalog?.game(id)
            val pkg = settings.installed[id]
            if (catalog != null && g != null && pkg != null) UninstallDialog(g, pkg, catalog, settings.installed) { uninstallId = null }
            else LaunchedEffect(id) { uninstallId = null }
        }
        if (gamepad && catalog != null && settings.setupDone) {
            ControllerHints(
                pad = pad,
                canSave = favoriteTarget() != null || (openHandheldId == null && (openGameId ?: FocusedGame.id) != null),
                saved = favoriteTarget()?.let { it in games.androidports.app.LibraryStore.favorites }
                    ?: ((openGameId ?: FocusedGame.id)?.let { it in state.favorites } == true),
                favorite = favoriteTarget() != null,
                showUndo = undoHere,
                onUndo = undoDice,
                onSave = {
                    val fav = favoriteTarget()
                    if (fav != null) toggleLibraryFavorite(context, haptics, fav)
                    else (openGameId ?: FocusedGame.id)?.let { onToggleFavorite(it); haptics.perform(Haptic.Heart) }
                },
                showSearch = searchHere,
                onSearch = startSearch,
                menuOpen = quickMenu,
                onMenu = { if (it && !quickMenu) menuLibGame = libraryGameHere(); quickMenu = it },
                menuAbove = hintBottom,
                // Library, a port highlighted: A plays it, Y opens its page (instead of Search), and the menu can uninstall it.
                libraryPlay = libraryGameHere() != null,
                libraryDetails = libraryGameHere()?.takeIf { !it.startsWith("app:") } != null,
                onPlay = { libraryGameHere()?.let(playLibraryGame) },
                onDetails = { libraryGameHere()?.takeIf { !it.startsWith("app:") }?.let { openGameId = it } },
                onUninstall = menuLibGame?.let { id -> { uninstallLibraryGame(id) } },
                onRefresh = onRefresh,
                onRefreshPage = { onRefresh(); games.androidports.app.PadInput.pageRefresh?.invoke() },
                onDice = { haptics.perform(Haptic.Dice); rollDice() },
                onSaved = { openGameId = null; openHandheldId = null; overlay = Overlay.Saved },
                onDownloads = { openGameId = null; openHandheldId = null; overlay = Overlay.Downloads },
                // Portrait with the dock (or touch bar) at the bottom: sits just above it instead of on top of it.
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                    .padding(end = 12.dp, bottom = hintBottom).onSizeChanged { cornerWidth = it.width },
            )
        } else if (catalog != null && settings.setupDone) {
            // No controller: a round button in the same corner opens the quick menu.
            QuickMenuButton(
                pad = pad,
                menuOpen = quickMenu,
                onMenu = { quickMenu = it },
                menuAbove = cornerBottom,
                onRefresh = onRefresh,
                onRefreshPage = { onRefresh(); games.androidports.app.PadInput.pageRefresh?.invoke() },
                onDice = { haptics.perform(Haptic.Dice); rollDice() },
                onSaved = { openGameId = null; openHandheldId = null; overlay = Overlay.Saved },
                onDownloads = { openGameId = null; openHandheldId = null; overlay = Overlay.Downloads },
                big = portrait,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                    .padding(end = 12.dp, bottom = cornerBottom).onSizeChanged { cornerWidth = it.width },
            )
        }

        if (!settings.setupDone && rawState.settingsLoaded) {
            SetupScreen(
                settings, onSettings,
                deviceCandidate = deviceGuess ?: device?.handheld,
                checkingDevice = !detectDone,
                deviceImage = { h -> catalog?.imageUrl(h.hero ?: h.images.firstOrNull()) },
                catalog = catalog,
            )
        }

        // Frosted snapshot behind open popups (Glass.kt): drawn over the page, under the popup's own window.
        GlassBackdrop()

        // "Which version?" for updates whose release has several APKs.
        ApkChoiceDialog()

        if (showSuggest) {
            SuggestPortDialog(submissions, onDismiss = { showSuggest = false }, device = device, catalog = catalog)
        }

        if (showAbout) {
            AlertDialog(
                onDismissRequest = { showAbout = false },
                title = { PortalWordmark(24.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Explore the world of Android ports of console & PC games.")
                        OutlinedButton(onClick = { context.openUrl("$SITE_URL/contact-us") }, modifier = Modifier.fillMaxWidth().padFocus(androidx.compose.foundation.shape.RoundedCornerShape(50))) {
                            Text("Report an issue or suggestion")
                        }
                        catalog?.let { Text("Catalog version ${it.version}", fontSize = 12.sp, color = Muted) }
                        Text("Made with ❤︎ by Monto", fontSize = 12.sp, color = Muted)
                    }
                },
                confirmButton = { TextButton(onClick = { context.openUrl(SITE_URL) }) { Text("Website") } },
                dismissButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } },
            )
        }
        }
    // Settings > Navigate > Dock Order: rearranging the dock, over everything, lit up where the dock is.
    if (DockOrderEdit.open) DockOrderEditor(
        DockOrder.tabs, dockAtBottom = dockBottom || touchBar,
        onSave = { o -> onSettings { it.copy(dockOrder = if (o == MainTab.entries.toList()) emptyList() else o.map { t -> t.name }) }; DockOrderEdit.open = false },
        onClose = { DockOrderEdit.open = false },
    )
    // Phones and single-screen handhelds: the screensaver over the whole app (on dual screens it's on the other one).
    MainScreensaver()
    }
    }
}

/** Always-visible bar: the tab dock on the left (a back arrow and title on detail pages) and the action icons on the right. */
@Composable
private fun TopBar(
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    pad: PadMap,
    haptics: Haptics,
    showBack: Boolean,
    syncing: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onDice: () -> Unit,
    canUndoDice: Boolean,
    onUndoDice: () -> Unit,
    onSettings: () -> Unit,
    onInfo: () -> Unit,
    showDock: Boolean = true,
    /** Portrait with the dock at the bottom: the PORTAL wordmark sits where the dock would be. */
    showLogo: Boolean = false,
    /** For the downloads pop-out (game covers) and its Manage Downloads button. */
    catalog: games.androidports.core.Catalog? = null,
    onDownloads: () -> Unit = {},
    onSaved: () -> Unit = {},
    /** The open page is one opened over a tab (not a game or device page): its title may sit beside the back arrow. */
    barWithBack: Boolean = false,
    onOpenGame: (String) -> Unit = {},
) {
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 480
    val landscapeBar = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    var menu by TopBarMenu::open
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
    ) {
        // The dock takes whatever room the action icons leave and squeezes its tabs to fit, so nothing is pushed off screen.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            // The back arrow slides in on detail pages, nudging the dock along, and slides away again on the way back.
            AnimatedVisibility(
                visible = showBack,
                enter = androidx.compose.animation.expandHorizontally(tween(260)) + fadeIn(tween(200)),
                exit = androidx.compose.animation.shrinkHorizontally(tween(240)) + fadeOut(tween(160)),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(32.dp).padFocus(androidx.compose.foundation.shape.CircleShape)) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
            }
            // Slides down into place when the dock is moved to the top in Settings (and back up when moved away).
            // The dock and the PORTAL wordmark share one spot (stacked), so while one leaves and the other arrives neither
            // squeezes the other: the wordmark used to be cut in half for a moment when the dock moved.
            DockOrLogo(showDock, showLogo, tab, onTab, pad)
            // Dock at the bottom (landscape): the page's search, sort and filters fill the space instead. Coming from or
            // going to a page without them, the row fades and slides in or out; between two pages that both have one
            // it just stays.
            val barContent = TopBarToolbar.content
            var lastBar by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
            if (barContent != null) lastBar = barContent
            AnimatedVisibility(
                // Pages opened over a tab (Downloads, Settings, Saved) keep their title up here next to the back arrow.
                visible = barContent != null && !showDock && (!showBack || barWithBack),
                modifier = Modifier.weight(1f, fill = false),
                enter = fadeIn(tween(220)) + androidx.compose.animation.slideInVertically(tween(260)) { -it / 2 },
                exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutVertically(tween(200)) { -it / 2 },
            ) { lastBar?.invoke() }
        }
        if (syncing) CircularProgressIndicator(Modifier.padding(end = 6.dp).size(18.dp), strokeWidth = 2.dp)

        // Downloads in progress (or waiting to install): a small progress ring that opens the list.
        DownloadsButton(catalog, onDownloads, onOpenGame)
        // Undo for the dice: back to the previous rolled game, or to where you were before rolling.
        AnimatedVisibility(
            visible = canUndoDice,
            enter = androidx.compose.animation.expandHorizontally(tween(200)) + fadeIn(tween(160)),
            exit = androidx.compose.animation.shrinkHorizontally(tween(200)) + fadeOut(tween(120)),
        ) {
            IconButton(onClick = onUndoDice, modifier = Modifier.size(38.dp).padFocus(androidx.compose.foundation.shape.CircleShape)) { Icon(ApIcons.Undo, contentDescription = "Previous random game") }
        }
        val glow = remember { Animatable(0f) }
        val shake = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val base = LocalContentColor.current
        IconButton(
            onClick = {
                scope.launch {
                    haptics.perform(Haptic.Dice)
                    launch { glow.animateTo(1f, tween(120)) }
                    for (a in listOf(-16f, 14f, -10f, 7f, -3f, 0f)) shake.animateTo(a, tween(45))
                    onDice()
                    glow.animateTo(0f, tween(350))
                }
            },
            modifier = Modifier.size(38.dp).padFocus(androidx.compose.foundation.shape.CircleShape),
        ) {
            val g = glow.value
            DiceIcon(
                22.dp, base,
                Modifier.graphicsLayer { rotationZ = shake.value; scaleX = 1f + 0.15f * g; scaleY = 1f + 0.15f * g },
                // Rolling: the die fills with the pink/purple gradient and its outline and pips turn white.
                brush = if (g > 0.01f) androidx.compose.ui.graphics.SolidColor(lerp(base, androidx.compose.ui.graphics.Color.White, g)) else null,
                fill = g,
            )
        }
        // ⋮ menu (every screen size and orientation): Saved Games, Submit Port and Settings.
        run {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp).padFocus(androidx.compose.foundation.shape.CircleShape)) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                val ap = LocalAp.current
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                    containerColor = ap.sheetBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, ap.outline),
                    shadowElevation = 12.dp,
                    modifier = Modifier.widthIn(min = 210.dp).padding(horizontal = 6.dp),
                ) {
                    // Its own window: hand the sticks over, and the button that opened it (Select by default) closes it.
                    PopupStickNav()
                    val openKey = games.androidports.app.LocalPadMap.current.button(PadAction.OpenSettings).key
                    // Opened with the controller (its Settings button): the highlight starts on the first item.
                    val firstItem = remember { FocusRequester() }
                    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { firstItem.requestFocus() } }
                    Column(Modifier.onPreviewKeyEvent { e ->
                        if (e.key == openKey) { if (e.type == KeyEventType.KeyDown) menu = false; true } else false
                    }) {
                        MenuRow("Saved Games", null, androidx.compose.material.icons.Icons.Filled.Favorite, modifier = Modifier.focusRequester(firstItem)) { menu = false; onSaved() }
                        MenuRow("Submit Port", null, ApIcons.Lightbulb) { menu = false; haptics.perform(Haptic.Select); onAdd() }
                        MenuRow("Settings", null, Icons.Filled.Settings) { menu = false; onSettings() }
                    }
                }
            }
        }
    }
}

/**
 * The top dock and the PORTAL wordmark, stacked in one spot. Its own function (outside the top bar's Row) so these are
 * the plain AnimatedVisibility, not the Row one, which would also lay the two out side by side.
 */
@Composable
private fun DockOrLogo(showDock: Boolean, showLogo: Boolean, tab: MainTab, onTab: (MainTab) -> Unit, pad: games.androidports.app.PadMap) {
    Box(contentAlignment = Alignment.CenterStart) {
        AnimatedVisibility(
            visible = showDock,
            enter = slideInVertically(tween(320)) { -it } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(240)) { -it } + fadeOut(tween(160)),
        ) { TopDock(tab, onTab, pad, padReachable = true) }
        AnimatedVisibility(
            visible = showLogo && !showDock,
            enter = fadeIn(tween(260, delayMillis = 80)) + slideInVertically(tween(320)) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { -it / 2 },
        ) { PortalWordmark(22.sp, Modifier.padding(start = 10.dp).wrapContentWidth(unbounded = true)) }
    }
}

/** Whether the top bar's ⋮ menu is open (the controller's Settings button opens it too). */
object TopBarMenu {
    var open by mutableStateOf(false)
}

/** One row of the top-right menu: an icon in a soft tile, the name, and an optional line under it. */
@Composable
private fun MenuRow(title: String, subtitle: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp).clip(shape).padFocus(shape).clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(shape)
                .background(if (accent) ButtonBrush else androidx.compose.ui.graphics.SolidColor(LocalAp.current.tagBg)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (accent) androidx.compose.ui.graphics.Color.White else AccentSoft, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.padding(end = 8.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            subtitle?.let { Text(it, fontSize = 11.sp, color = Muted) }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun LoadingOrError(state: UiState, onRefresh: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (state.syncError != null && !state.syncing) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.syncError)
                TextButton(onClick = onRefresh) { Text("Try again") }
            }
        } else {
            CircularProgressIndicator()
        }
    }
}

/** Where the user was when they last left the app, kept briefly so a quick return lands in the same place. */
private class ResumeState(val tab: MainTab, val overlay: Overlay?, val gameId: String?, val handheldId: String?)

private const val RESUME_WINDOW_MS = 30 * 60 * 1000L

/** Lives as long as the app's process: false on a cold start. */
private object AppSession { var warm = false }

private fun loadResume(context: Context): ResumeState {
    val p = context.getSharedPreferences("resume", Context.MODE_PRIVATE)
    // A fresh start (the app was swiped away, force-stopped or restarted) always opens on the Launch Page. Picking up
    // where the user left off only applies while the app is still running in the background.
    val fresh = AppSession.warm && System.currentTimeMillis() - p.getLong("at", 0L) < RESUME_WINDOW_MS
    AppSession.warm = true
    // The page chosen in Settings › Navigate › Launch Page (kept here too, so it's known before settings load).
    val launch = runCatching { MainTab.valueOf(p.getString("launch", "") ?: "") }.getOrDefault(MainTab.Home)
    if (!fresh) return ResumeState(launch, null, null, null)
    val tab = runCatching { MainTab.valueOf(p.getString("tab", "") ?: "") }.getOrDefault(launch)
    val overlay = runCatching { Overlay.valueOf(p.getString("overlay", "") ?: "") }.getOrNull()
    return ResumeState(tab, overlay, p.getString("game", null), p.getString("handheld", null))
}

private fun saveResume(context: Context, tab: MainTab, overlay: Overlay?, gameId: String?, handheldId: String?) {
    context.getSharedPreferences("resume", Context.MODE_PRIVATE).edit()
        .putLong("at", System.currentTimeMillis())
        .putString("tab", tab.name).putString("overlay", overlay?.name)
        .putString("game", gameId).putString("handheld", handheldId)
        .apply()
}

/**
 * The faded screenshot behind Home and Games. It only switches once the highlight has rested on a game for a moment
 * (so holding the D-pad doesn't load an image per game), and it asks for a small image: it's faded to ~15% anyway.
 */
@Composable
private fun BackgroundArt(catalog: games.androidports.core.Catalog, gameId: () -> String?) {
    val context = LocalContext.current
    val wanted = gameId()
    var shown by remember { mutableStateOf(wanted) }
    // The original game's fan art, else its original screenshot (the port's own screenshots aren't used here).
    fun urlOf(id: String?) = id?.let(catalog::game)?.let { g -> catalog.imageUrl(g.fanArt ?: g.screenshot ?: g.cover) }
    fun requestOf(u: String) = coil.request.ImageRequest.Builder(context).data(u).size(360, 640).crossfade(false).build()
    LaunchedEffect(wanted) {
        // A short pause before switching, so skimming quickly across a rail doesn't flicker through every game.
        if (wanted != null && shown != null) kotlinx.coroutines.delay(300)
        // Load the new picture first, so the cross-fade goes from the old art straight to the new one (no dip to empty).
        urlOf(wanted)?.let { u -> runCatching { coil.Coil.imageLoader(context).execute(requestOf(u)) } }
        shown = wanted
    }
    val url = urlOf(shown)
    val alpha = if (LocalAp.current.dark) 0.16f else 0.10f
    // Old art fades out as the new art fades in; with no game (another page, a device rail) it fades away entirely.
    androidx.compose.animation.Crossfade(targetState = url, animationSpec = androidx.compose.animation.core.tween(550), label = "bgArt") { u ->
        if (u != null) {
            val request = remember(u) { requestOf(u) }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = alpha,
                modifier = Modifier.fillMaxSize(),
            )
        } else Box(Modifier.fillMaxSize())
    }
}

/** Bottom-right hint card: the controller's Save, Search and Menu buttons, in the chosen style, each tappable. */
@Composable
private fun ControllerHints(
    pad: games.androidports.app.PadMap,
    canSave: Boolean,
    saved: Boolean,
    /** X favorites (Library star) instead of saving (heart): installed ports. */
    favorite: Boolean = false,
    showUndo: Boolean = false,
    onUndo: () -> Unit = {},
    onSave: () -> Unit,
    showSearch: Boolean,
    onSearch: () -> Unit,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    menuAbove: androidx.compose.ui.unit.Dp = 10.dp,
    onRefresh: () -> Unit,
    onRefreshPage: () -> Unit = onRefresh,
    onDice: () -> Unit,
    onSaved: () -> Unit,
    onDownloads: () -> Unit,
    libraryPlay: Boolean = false,
    libraryDetails: Boolean = false,
    onPlay: () -> Unit = {},
    onDetails: () -> Unit = {},
    /** The quick menu's Uninstall for the highlighted Library port; null hides it. */
    onUninstall: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ap = LocalAp.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Box(modifier) {
        Row(
            // The selector is never drawn over this card.
            Modifier.coversFocusRing().clip(shape).background(ap.dockBg.copy(alpha = 0.92f)).border(1.dp, ap.outline, shape).padding(horizontal = 6.dp, vertical = 4.dp)
                .animateContentSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            @Composable
            fun hint(action: PadAction, label: String, enabled: Boolean, onClick: () -> Unit) {
                // A cleared button has no hint.
                if (!pad.isBound(action)) return
                Row(
                    Modifier.clip(shape).focusProperties { canFocus = false }.clickable(enabled = enabled, onClick = onClick)
                        .graphicsLayer { alpha = if (enabled) 1f else 0.45f }.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    PadGlyph(pad.button(action), pad.style, 18.dp)
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ap.text)
                }
            }
            // The Library cover flow has the highlight: D-pad steps through it, spinning the right stick races through.
            if (PageHints.coverFlow) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    StickSpinGlyph(20.dp, ap.text)
                    Text("Scroll", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ap.text)
                }
            }
            if (PageHints.refresh) hint(PadAction.Refresh, "Refresh", true, onRefreshPage)
            // A Library port with the highlight: A plays it, Y opens its page.
            if (libraryPlay) hint(PadAction.Confirm, "Play", true, onPlay)
            if (libraryDetails) hint(PadAction.Search, "Details", true, onDetails)
            // Save only shows when there's a game to save (a game page, or a game card with the highlight).
            // Undo (a rolled game's page) sits left of Save, on the Search button.
            if (showUndo) hint(PadAction.Search, "Undo", true, onUndo)
            if (canSave) hint(PadAction.Save, if (favorite) (if (saved) "Unfavorite" else "Favorite") else if (saved) "Unsave" else "Save", true, onSave)
            if (showSearch && !showUndo && !libraryDetails) hint(PadAction.Search, "Search", true, onSearch)
            hint(PadAction.QuickMenu, "Menu", true) { onMenu(!menuOpen) }
        }
    }
    // Start's quick menu: a frosted-glass panel that rises from the corner over a blurred page. D-pad to choose, A to
    // pick, B or Start to close; a tap outside closes it too.
    if (menuOpen) QuickMenu(pad, onMenu, onRefreshPage, onRefresh, onDice, onSaved, onDownloads, bottomOffset = menuAbove + 48.dp, onUninstall = onUninstall)
}

/**
 * Without a controller: a round button in the corner that opens the same quick menu (an icon, no words).
 */
@Composable
private fun QuickMenuButton(
    pad: games.androidports.app.PadMap,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    menuAbove: androidx.compose.ui.unit.Dp = 10.dp,
    onRefresh: () -> Unit,
    onRefreshPage: () -> Unit,
    onDice: () -> Unit,
    onSaved: () -> Unit,
    onDownloads: () -> Unit,
    /** Portrait: 20% bigger, easier to hit with a thumb. */
    big: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val ap = LocalAp.current
    val circle = androidx.compose.foundation.shape.CircleShape
    val k = if (big) 1.2f else 1f
    Box(
        modifier.coversFocusRing().size(46.dp * k).clip(circle).background(ap.dockBg.copy(alpha = 0.92f)).border(1.dp, ap.outline, circle)
            .focusProperties { canFocus = false }.clickable { onMenu(!menuOpen) },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp * k).clip(circle).background(ButtonBrush), contentAlignment = Alignment.Center) {
            Icon(ApIcons.QuickMenu, contentDescription = "Quick menu", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp * k))
        }
    }
    if (menuOpen) QuickMenu(pad, onMenu, onRefreshPage, onRefresh, onDice, onSaved, onDownloads, bottomOffset = menuAbove + 46.dp * k + 10.dp)
}

@Composable
private fun QuickMenu(
    pad: games.androidports.app.PadMap,
    onMenu: (Boolean) -> Unit,
    onRefreshPage: () -> Unit,
    onRefresh: () -> Unit,
    onDice: () -> Unit,
    onSaved: () -> Unit,
    onDownloads: () -> Unit,
    /** How far above the bottom of the screen the panel sits (just above the button or card that opened it). */
    bottomOffset: androidx.compose.ui.unit.Dp = 58.dp,
    /** Uninstall the Library port that had the highlight (shown under Downloads), or null. */
    onUninstall: (() -> Unit)? = null,
) {
    val ap = LocalAp.current
    // Opening grows the panel out of the corner button; closing shrinks it back into the button, then removes it.
    val rise = remember { Animatable(0f) }
    val closeScope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            closeScope.launch {
                rise.animateTo(0f, androidx.compose.animation.core.tween(170, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                onMenu(false)
            }
        }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // The menu's own window is just the panel, tucked into the corner above the hint card. The page around it stays
        // as it is (no dim, no blur); only what's behind the panel is frosted (snapshot glass). A tap outside the panel
        // closes it.
        val view = androidx.compose.ui.platform.LocalView.current
        val dens = androidx.compose.ui.platform.LocalDensity.current
        // Snapshot glass (Glass.kt): a frosted picture of the page behind, taken as the menu opens, under a dark tint
        // and a faint grain. The same on every phone and Android version.
        val glass = ap.sheetBg.copy(alpha = if (Potato.on) 0.97f else 0.66f)
        val activity = androidx.compose.ui.platform.LocalContext.current.glassActivity()
        var snap by remember { mutableStateOf<Glass.Snapshot?>(null) }
        LaunchedEffect(Unit) { activity?.let { snap = Glass.capture(it) } }
        // Placed in the corner before its first frame (doing it a frame later showed it in the middle of the screen
        // first, then jumped).
        remember(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@remember false
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            // No system open/close animation: the panel does its own (out of / back into the button).
            window.setWindowAnimations(0)
            window.setLayout(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setGravity(android.view.Gravity.BOTTOM or android.view.Gravity.END)
            window.attributes = window.attributes.also {
                it.x = with(dens) { 12.dp.roundToPx() }
                it.y = with(dens) { bottomOffset.roundToPx() }
            }
            val radius = with(dens) { 24.dp.toPx() }
            window.setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = radius
                setColor(android.graphics.Color.TRANSPARENT)
            })
            true
        }
        LaunchedEffect(Unit) { rise.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 520f)) }
        FocusRingHost {
            run {
                val panel = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
                val first = remember { FocusRequester() }
                // With a controller, take the menu's window out of touch mode first: otherwise its first button press only
                // woke the highlight up (on the top item) instead of doing anything, so Start didn't close the menu.
                val padConnectedHere = LocalGamepadConnected.current
                LaunchedEffect(Unit) {
                    if (padConnectedHere) runCatching { view.requestFocusFromTouch() }
                    kotlinx.coroutines.delay(60)
                    runCatching { first.requestFocus() }
                }
                Column(
                    // Snug: as wide as the longest item plus a little room, not more.
                    Modifier.width(212.dp)
                        .onPreviewKeyEvent { e ->
                            val k = e.key
                            if (k == pad.button(PadAction.QuickMenu).key || k == pad.button(PadAction.Back).key || k == Key.Back) {
                                if (e.type == KeyEventType.KeyDown) close()
                                true
                            } else false
                        }
                        .snapshotGlass({ snap }, glass, content = Modifier.graphicsLayer {
                            alpha = rise.value.coerceIn(0f, 1f)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
                            // From the button's size up to full size, anchored on the corner the button sits in.
                            val r = rise.value
                            scaleX = 0.2f + 0.8f * r; scaleY = scaleX
                            // And down onto the button itself (it sits just below the panel's corner).
                            translationX = -(1f - r) * 20.dp.toPx()
                            translationY = (1f - r) * 24.dp.toPx()
                        }
                        // No drop shadow: under a see-through panel it showed through as a dark box along the inner
                        // right and bottom edges. A soft light wash and a bright rim make the glass instead.
                        .clip(panel))
                        .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f), androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color(0xFFA64DF0).copy(alpha = 0.10f))))
                        .border(1.dp, Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.35f), androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f), androidx.compose.ui.graphics.Color(0xFFFF5BB8).copy(alpha = 0.3f))), panel)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "QUICK MENU", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = ap.muted,
                        modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 6.dp),
                    )
                    val rowShape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                    // With a controller: the button that does the same thing from anywhere (L3 = Refresh, R3 = dice).
                    val padMap = games.androidports.app.LocalPadMap.current
                    val padOn = LocalGamepadConnected.current
                    PopupStickNav()
                    @Composable
                    fun item(label: String, colors: List<androidx.compose.ui.graphics.Color>, m: Modifier = Modifier, onClick: () -> Unit, hint: PadAction? = null, icon: @Composable () -> Unit) {
                        Row(
                            m.fillMaxWidth().clip(rowShape).padFocus(rowShape).clickable { onClick(); close() }.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp)).background(Brush.linearGradient(colors)), contentAlignment = Alignment.Center) { icon() }
                            // The label fills the row, so the button hints all line up on the right edge, one above the other.
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ap.text, modifier = Modifier.weight(1f))
                            if (padOn && hint != null && padMap.isBound(hint)) Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { PadGlyph(padMap.button(hint), padMap.style, 22.dp) }
                        }
                    }
                    val w = androidx.compose.ui.graphics.Color.White
                    val iconMod = Modifier.size(19.dp)
                    item("Refresh", listOf(androidx.compose.ui.graphics.Color(0xFF22D3EE), androidx.compose.ui.graphics.Color(0xFF3B82F6)), Modifier.focusRequester(first), onRefreshPage, hint = PadAction.Refresh) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Refresh, null, tint = w, modifier = iconMod)
                    }
                    item("Roll the dice", listOf(androidx.compose.ui.graphics.Color(0xFFFF5BB8), androidx.compose.ui.graphics.Color(0xFFA64DF0)), onClick = onDice, hint = PadAction.Random) { DiceIcon(19.dp, w) }
                    item("Saved Games", listOf(androidx.compose.ui.graphics.Color(0xFFFF6B9A), androidx.compose.ui.graphics.Color(0xFFE0247A)), onClick = onSaved) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Favorite, null, tint = w, modifier = iconMod)
                    }
                    item("Downloads", listOf(androidx.compose.ui.graphics.Color(0xFF22C55E), androidx.compose.ui.graphics.Color(0xFF0EA5E9)), onClick = onDownloads) {
                        androidx.compose.material3.Icon(ApIcons.Download, null, tint = w, modifier = iconMod)
                    }
                    if (onUninstall != null) item("Uninstall", listOf(androidx.compose.ui.graphics.Color(0xFFF87171), androidx.compose.ui.graphics.Color(0xFFDC2626)), onClick = onUninstall) {
                        androidx.compose.material3.Icon(ApIcons.Delete, null, tint = w, modifier = iconMod)
                    }
                }
            }
        }
    }
}

/** Draws and lays out the content at [scale] times its size (it gets 1/[scale] of the room, so it still fits). */
private fun Modifier.scaledLayout(scale: Float): Modifier = this.layout { m, c ->
    val inner = c.copy(
        minWidth = 0, minHeight = 0,
        maxWidth = if (c.hasBoundedWidth) (c.maxWidth / scale).toInt() else c.maxWidth,
        maxHeight = if (c.hasBoundedHeight) (c.maxHeight / scale).toInt() else c.maxHeight,
    )
    val p = m.measure(inner)
    val w = (p.width * scale).toInt()
    val h = (p.height * scale).toInt()
    layout(w, h) {
        p.placeWithLayer(0, 0) {
            scaleX = scale; scaleY = scale
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        }
    }
}

/**
 * A touch area that does nothing: touches landing here (and not on its children) stop here instead of reaching the
 * page underneath. Nothing is consumed, so the children's own taps work as normal.
 */
private fun Modifier.swallowTaps(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent()
    }
}

/**
 * How far lists scroll to show the highlighted item: like the default, but leaving some room before it and more after
 * it, so the item (and a little of what follows) isn't cut off at the edge.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun padBringIntoView(afterDp: Float) = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val density = android.content.res.Resources.getSystem().displayMetrics.density
        val before = 16f * density
        val after = minOf(afterDp * density, containerSize * 0.45f)
        val start = offset - before
        val end = offset + size + after
        return when {
            // Bigger than the space: line its top up.
            size + before + after >= containerSize -> if (offset < 0f || offset + size > containerSize) start else 0f
            start < 0f -> start
            end > containerSize -> end - containerSize
            else -> 0f
        }
    }
}

/**
 * The downloads button in the top bar: always there, with a ring that fills with the overall progress while anything
 * is downloading. Tap it for a quick pop-out of the downloads (each with its own actions) and a Manage Downloads button
 * that opens the full Download Manager page.
 */
@Composable
private fun DownloadsButton(catalog: games.androidports.core.Catalog?, onManage: () -> Unit, onOpenGame: (String) -> Unit = {}) {
    val states by games.androidports.app.ApkInstaller.states.collectAsState()
    val items = states.entries.toList()
    var open by remember { mutableStateOf(false) }
    val inFlight = items.mapNotNull {
        when (val st = it.value) {
            is games.androidports.app.DownloadState.Running -> st.progress ?: 0f
            is games.androidports.app.DownloadState.Paused -> st.progress ?: 0f
            else -> null
        }
    }
    val active = inFlight.isNotEmpty()
    val waiting = items.any { it.value is games.androidports.app.DownloadState.Ready }
    val overall = if (inFlight.isEmpty()) 1f else inFlight.average().toFloat()
    val shown by androidx.compose.animation.core.animateFloatAsState(overall, label = "dlRing")
    val ap = LocalAp.current
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(38.dp).padFocus(androidx.compose.foundation.shape.CircleShape)) {
            Box(contentAlignment = Alignment.Center) {
                if (active) {
                    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
                        val sw = 2.5.dp.toPx()
                        val inset = sw / 2f
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        drawArc(ap.muted.copy(alpha = 0.3f), 0f, 360f, false, androidx.compose.ui.geometry.Offset(inset, inset), arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                        drawArc(
                            Brush.sweepGradient(listOf(androidx.compose.ui.graphics.Color(0xFFE040A8), androidx.compose.ui.graphics.Color(0xFFA64DF0), androidx.compose.ui.graphics.Color(0xFFE040A8))),
                            -90f, 360f * shown, false, androidx.compose.ui.geometry.Offset(inset, inset), arcSize,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        )
                    }
                }
                Icon(ApIcons.Download, contentDescription = "Downloads", modifier = Modifier.size(if (active) 13.dp else 22.dp))
                // A dot when something is waiting to be installed.
                if (waiting && !active) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(0xFF22C55E)))
            }
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            containerColor = ap.sheetBg,
            border = androidx.compose.foundation.BorderStroke(1.dp, ap.outline),
            shadowElevation = 14.dp,
            modifier = Modifier.widthIn(min = 300.dp, max = 380.dp),
        ) {
            // Its own selector host (the pop-out is a separate window), so the controller highlight is the same pink
            // glow as everywhere else; the left stick moves it too, and it starts on the first thing in the list.
            PopupStickNav()
            val firstFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            val padHere = LocalGamepadConnected.current
            if (padHere) LaunchedEffect(Unit) { kotlinx.coroutines.delay(90); runCatching { firstFocus.requestFocus() } }
            FocusRingHost {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.isEmpty()) {
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(ap.tagBg), contentAlignment = Alignment.Center) {
                            Icon(ApIcons.Download, null, tint = ap.muted, modifier = Modifier.size(18.dp))
                        }
                        Text("Nothing downloading right now.", fontSize = 13.sp, color = ap.muted)
                    }
                } else {
                    items.forEachIndexed { i, (gameId, st) ->
                        DownloadRow(gameId, st, catalog, coverFocus = if (i == 0) firstFocus else null, onOpenGame = { open = false; onOpenGame(it) })
                    }
                }
                val btn = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                Box(
                    Modifier.fillMaxWidth().height(40.dp)
                        .then(if (items.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier)
                        .clip(btn).background(ButtonBrush).padFocus(btn)
                        .clickable { open = false; onManage() },
                    contentAlignment = Alignment.Center,
                ) { Text("Manage Downloads", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            }
            }
        }
    }
}
