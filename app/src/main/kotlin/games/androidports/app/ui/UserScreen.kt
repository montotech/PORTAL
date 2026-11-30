package games.androidports.app.ui

import games.androidports.app.Potato
import androidx.compose.ui.layout.positionInWindow
import games.androidports.app.StickNoRefresh

import androidx.compose.ui.input.nestedscroll.nestedScroll

import games.androidports.app.PadInput
import androidx.compose.foundation.focusable
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.composed
import androidx.compose.foundation.combinedClickable
import games.androidports.app.PadAction
import games.androidports.app.LocalPadMap

import games.androidports.app.Haptic

import games.androidports.app.LocalHaptics

import androidx.compose.material.icons.filled.KeyboardArrowUp

import androidx.compose.material.icons.filled.KeyboardArrowDown

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.positionInParent

import androidx.compose.animation.animateContentSize

import androidx.compose.ui.focus.focusRequester

import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.ui.input.key.type

import androidx.compose.ui.input.key.key

import androidx.compose.ui.input.key.onPreviewKeyEvent

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.app.DeviceProfile
import games.androidports.app.PortUpdates
import androidx.compose.material.icons.filled.Close
import games.androidports.app.driverTip
import games.androidports.app.UiState
import games.androidports.core.CompatFilter
import games.androidports.core.filtered
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import games.androidports.core.systems
import games.androidports.core.systemCounts

/** Personal tab: this device, suggestions, your interests and your saved ports. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun UserScreen(
    state: UiState,
    device: DeviceProfile?,
    onOpenGame: (String) -> Unit,
    onOpenHandheld: (String) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleSaved: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    onHideSuggested: () -> Unit,
    onShowSuggested: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    /** "Run well here": the Compatibility page, showing Great/Perfect reports from devices like this one. */
    onOpenRunsWell: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onInterests: (systems: Set<String>, genres: Set<String>, perspectives: Set<String>) -> Unit = { _, _, _ -> },
    /** The user picked their device by hand (null = go back to detecting it). */
    onChooseDevice: (games.androidports.core.Handheld?) -> Unit = {},
    deviceGuess: games.androidports.core.Handheld? = null,
    onConfirmDevice: (games.androidports.core.Handheld) -> Unit = {},
    onRejectDevice: (games.androidports.core.Handheld) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val catalog = state.catalog ?: return
    val context = LocalContext.current
    val mine = remember(catalog, state.settings.installed) {
        state.settings.installed.keys.mapNotNull(catalog::game).sortedBy { it.name.lowercase() }
    }
    val saved = remember(catalog, state.favorites) {
        state.favorites.mapNotNull(catalog::game).sortedBy { it.name.lowercase() }
    }
    // Ports just saved or unsaved stay in place for a few seconds with "Saved!" / "Removed" and Undo on them,
    // instead of vanishing from (or jumping into) a rail straight away. Refreshing ends them at once.
    val pins = rememberHeartPins(state.favorites)
    val changes = pins.changes(state.favorites)
    val hidden = state.favorites - changes.filterValues { it }.keys
    val unsavedPinned = changes.filterValues { !it }.keys
    val savedShown = remember(catalog, state.favorites, unsavedPinned) {
        (state.favorites + unsavedPinned).mapNotNull(catalog::game).sortedBy { it.name.lowercase() }
    }
    val refreshAll: () -> Unit = { pins.clear(); onRefresh() }
    // Games that other people rated Great/Perfect on a similar chip and RAM size.
    val runsWell = remember(catalog, device) {
        val d = device
        if (d == null || !d.toMatch().known) emptyList()
        else catalog.reports.filtered(CompatFilter(ratings = setOf("Perfect", "Great"), matchMyDevice = true), catalog, d.toMatch())
            .map { it.gameId }.distinct().mapNotNull(catalog::game).filter { !it.flags.delisted }.take(14)
    }
    // Suggested: reported Great/Perfect on a similar chip, RAM or GPU, plus ports that recommend this exact device.
    // Anything already installed or saved is left out.
    // Ports starred as Library favourites count the same as hearted (saved) ones: both are already the player's.
    val starred = games.androidports.app.LibraryStore.favorites
    val suggested = remember(catalog, device, hidden, starred, state.settings.installed) {
        suggestedForDevice(catalog, device, hidden + starred, state.settings.installed.keys)
    }
    // For You: ports matching the systems and genres picked under Your Interests.
    val favSystems = state.settings.favoriteSystems
    val favGenres = state.settings.favoriteGenres
    val favPersp = state.settings.favoritePerspectives
    val forYou = remember(catalog, favSystems, favGenres, favPersp, hidden, starred, state.settings.installed) {
        if (favSystems.isEmpty() && favGenres.isEmpty() && favPersp.isEmpty()) emptyList() else catalog.games.asSequence()
            .filter { !it.flags.delisted && it.id !in hidden && it.id !in starred && it.id !in state.settings.installed.keys }
            .map { g -> g to (2 * g.systems().count { it in favSystems } + g.genres.count { it in favGenres } + g.perspectives.count { it in favPersp }) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<games.androidports.core.Game, Int>> { it.second }.thenByDescending { it.first.stats.downloads }.thenByDescending { it.first.stats.popularity })
            .map { it.first }.take(20).toList()
    }
    val accent = SiteCyan
    var pickingDevice by remember { androidx.compose.runtime.mutableStateOf(false) }

    // Pull down to refresh (a finger only: controller scrolling never triggers it).
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = state.syncing, onRefresh = refreshAll, modifier = modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().nestedScroll(StickNoRefresh).verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = DockClearance),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Title, like the Play and Report pages (up in the top bar in landscape with the dock at the bottom).
        PageTitle(
            title = "User",
            subtitle = "Your device, saved ports and picks for you",
            colors = listOf(SiteCyan, Color(0xFF7A8CFF), Color(0xFFC06BFF)),
            tileColors = listOf(SiteCyan, Color(0xFF3B82F6), SitePurple),
            icon = { sz -> Icon(ApIcons.Person, null, tint = Color.White, modifier = Modifier.size(sz)) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // Not recognised automatically? Offer the closest catalog device to confirm.
        // Gone as soon as it's answered (Yes or No), and never shown once this phone is linked to a catalog device.
        var guessAnswered by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        deviceGuess?.takeIf { h -> guessAnswered != h.id && device?.handheld?.id != h.id }?.let { h ->
            DeviceConfirmCard(
                h, catalog.imageUrl(h.hero ?: h.images.firstOrNull()),
                { guessAnswered = h.id; onConfirmDevice(h) }, { guessAnswered = h.id; onRejectDevice(h) }, Modifier.padding(horizontal = 16.dp),
            )
        }

        // This device. The button in the corner folds it to a compact card (name, specs and storage), remembered.
        val uiPrefs = remember { context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE) }
        var compactDevice by remember { androidx.compose.runtime.mutableStateOf(uiPrefs.getBoolean("device_compact", false)) }
        val cardReq = remember { androidx.compose.ui.focus.FocusRequester() }
        val toggleReq = remember { androidx.compose.ui.focus.FocusRequester() }
        // The driver link and "Not your device?" sit inside the card: Down from the card reaches them.
        val driverReq = remember { androidx.compose.ui.focus.FocusRequester() }
        val notMineReq = remember { androidx.compose.ui.focus.FocusRequester() }
        val hasDriverLink = device?.driverTip() != null
        val hasAltDriver = device?.driverTip()?.altUrl != null
        val altDriverReq = remember { androidx.compose.ui.focus.FocusRequester() }
        val detailsReq = remember { androidx.compose.ui.focus.FocusRequester() }
        val cardConfirm = LocalPadMap.current.button(PadAction.Confirm).key
        // The fold button just folds / unfolds: the card shrinks or grows into place.
        val toggle: () -> Unit = {
            compactDevice = !compactDevice
            uiPrefs.edit().putBoolean("device_compact", compactDevice).apply()
        }
        // A on the whole card gives it a quick twirl instead; the contents swap at the halfway point, edge-on.
        val twirl = remember { androidx.compose.animation.core.Animatable(0f) }
        val twirlScope = androidx.compose.runtime.rememberCoroutineScope()
        val twirlToggle: () -> Unit = {
            twirlScope.launch {
                twirl.snapTo(0f)
                twirl.animateTo(90f, androidx.compose.animation.core.tween(170, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                compactDevice = !compactDevice
                uiPrefs.edit().putBoolean("device_compact", compactDevice).apply()
                twirl.snapTo(-90f)
                twirl.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 380f))
            }
        }
        val hhId = device?.handheld?.id
        var cardFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
        Box(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                .graphicsLayer { rotationX = twirl.value; cameraDistance = 14f * density },
        ) {
            Row(
                // With a controller, Right from the card reaches the fold button in its corner.
                Modifier.fillMaxWidth().focusRequester(cardReq)
                    .onFocusChanged { cardFocused = it.isFocused }
                    // A (or Enter) on the whole card folds / unfolds it; Details opens the device page. Only when the
                    // card itself has the highlight: on a link inside it (the drivers), A opens the link instead.
                    .onPreviewKeyEvent { e ->
                        // (All of the confirm keys only count while the card itself has the highlight: the A button
                        // arrives as a centre/Enter press, and without the brackets it folded the card even from a link.)
                        if (cardFocused && (e.key == cardConfirm || e.key == androidx.compose.ui.input.key.Key.Enter ||
                            e.key == androidx.compose.ui.input.key.Key.DirectionCenter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter)) {
                            // Slides open/closed, the same as the fold button (no flip).
                            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) toggle()
                            true
                        } else false
                    }
                    .focusProperties {
                    right = toggleReq
                    // Nothing to the left: stay put instead of dropping down to a rail.
                    left = androidx.compose.ui.focus.FocusRequester.Cancel
                    if (!compactDevice) down = if (hasDriverLink) driverReq else notMineReq
                }.clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.26f), SitePurple.copy(alpha = 0.18f))))
                    .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 500f))
                    .padFocus(RoundedCornerShape(16.dp))
                    // Not a catalog device (setup skipped): the card can't be clicked, which also took away its own
                    // focus spot. Its Down/Left/Right rules then landed on the links inside it instead, so Down from
                    // the driver link pointed back at the driver link and the selector got stuck there. Keep it focusable.
                    .then(if (device?.handheld == null) Modifier.focusable() else Modifier)
                    .clickable(enabled = device?.handheld != null) { device?.handheld?.let { onOpenHandheld(it.id) } }
                    .padding(start = 16.dp, top = if (compactDevice) 10.dp else 16.dp, bottom = if (compactDevice) 10.dp else 16.dp, end = if (compactDevice && hhId != null) 96.dp else 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactDevice) 12.dp else 14.dp),
            ) {
                val hh = device?.handheld
                // The device's picture on the left of its name and specs (a phone outline when it isn't a catalog device).
                val picSize = if (compactDevice) 52.dp else 116.dp
                val picMod = Modifier.size(picSize).clip(RoundedCornerShape(if (compactDevice) 10.dp else 14.dp)).deviceBackdrop()
                val heroUrl = hh?.let { catalog.imageUrl(it.hero ?: it.images.firstOrNull()) }
                if (heroUrl != null) {
                    AsyncImage(
                        model = heroUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = picMod.padding(if (compactDevice) 3.dp else 6.dp),
                    )
                } else if (device != null) {
                    Box(picMod, contentAlignment = Alignment.Center) {
                        Icon(DeviceKind.Phone.icon(), contentDescription = null, tint = Muted, modifier = Modifier.size(picSize * 0.45f))
                    }
                }
                val specs = listOfNotNull(device?.processor, device?.ram?.let { "$it RAM" }).joinToString(" · ")
                if (compactDevice) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(device?.name ?: "Unknown device", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(specs.ifBlank { "Processor not detected" }, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        device?.freeBytes?.let { free -> StorageBar(free, device?.totalBytes) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                        Text("THIS DEVICE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
                        Text(device?.name ?: "Unknown device", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(specs.ifBlank { "Processor not detected" }, fontSize = 13.sp, color = Muted)
                        device?.gpu?.let { SpecLine(ApIcons.Chip, "GPU: $it", 12) }
                        device?.freeBytes?.let { free -> StorageBar(free, device?.totalBytes) }
                        device?.driverTip()?.let { t ->
                            val label = t.headline.removePrefix("Recommended driver: ")
                            Text(
                                "Suggested driver: $label" + if (t.url != null) "  ↗" else "",
                                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SiteGreen,
                                modifier = Modifier.focusRequester(driverReq).focusProperties { up = cardReq; down = if (hasAltDriver) altDriverReq else notMineReq }
                                    .clip(RoundedCornerShape(6.dp)).padFocus(RoundedCornerShape(6.dp)).clickable { t.url?.let { context.openUrl(it) } }.padding(vertical = 2.dp),
                            )
                            // The alternate, smaller and quieter, between the driver and "Not your device?" for the D-pad.
                            if (t.altLabel != null && t.altUrl != null) {
                                Text(
                                    "Alternate driver: ${t.altLabel}  ↗",
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SiteGreen.copy(alpha = 0.8f),
                                    modifier = Modifier.focusRequester(altDriverReq).focusProperties { up = driverReq; down = notMineReq }
                                        .clip(RoundedCornerShape(6.dp)).padFocus(RoundedCornerShape(6.dp)).clickable { context.openUrl(t.altUrl) }.padding(vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            "Not your device?",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft,
                            modifier = Modifier.padding(top = 2.dp).focusRequester(notMineReq).focusProperties { up = if (hasAltDriver) altDriverReq else if (hasDriverLink) driverReq else cardReq }
                                .clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
                                .clickable { pickingDevice = true }.padding(horizontal = 4.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            // Details: the device's own page, bottom right of the card.
            if (hhId != null) {
                val pill = RoundedCornerShape(50)
                Text(
                    "Details", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LocalAp.current.text.copy(alpha = 0.85f), maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 10.dp)
                        .focusRequester(detailsReq).focusProperties { up = toggleReq; left = cardReq }
                        // Quiet, like the round fold button above it.
                        .clip(pill).background(Color.White.copy(alpha = 0.08f))
                        .padFocus(pill).clickable { onOpenHandheld(hhId) }.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            // Minimise / expand. The touch area is a good deal bigger than the round button, so a tap near it counts.
            Box(
                Modifier.align(Alignment.TopEnd).size(56.dp)
                    .pointerInput(Unit) { detectTapGestures { toggle() } },
                contentAlignment = Alignment.Center,
            ) {
            Box(
                Modifier.size(32.dp).focusRequester(toggleReq).focusProperties { left = cardReq; if (hhId != null) down = detailsReq }.clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .padFocus(CircleShape).clickable { toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (compactDevice) androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown else androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp,
                    contentDescription = if (compactDevice) "Show more about this device" else "Make this smaller",
                    tint = Muted, modifier = Modifier.size(20.dp),
                )
            }
            }
        }
        if (pickingDevice) {
            DevicePickerDialog(catalog, device?.handheld?.id, onPick = { h -> pickingDevice = false; onChooseDevice(h) }, onDismiss = { pickingDevice = false })
        }

        // Stats
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Saved", saved.size.toString(), SitePink, Modifier.weight(1f).focusProperties { left = androidx.compose.ui.focus.FocusRequester.Cancel }, onOpenSaved)
            StatTile("Installed", mine.size.toString(), SiteGreen, Modifier.weight(1f), onOpenLibrary)
            StatTile("Run well here", if (runsWell.isEmpty()) "–" else "${runsWell.size}+", SiteBlue, Modifier.weight(1f), onOpenRunsWell)
        }

        // Saved ports (the heart on any game)
        if (savedShown.isEmpty()) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionTitle("Saved Ports")
                Text("Tap the heart on any port to save it here.", color = Muted, fontSize = 13.sp)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Saved Ports", Modifier.weight(1f))
                    Text("See all", color = AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padFocus(RoundedCornerShape(10.dp)).clickable(onClick = onOpenSaved).padding(4.dp))
                }
                GameRail(null, savedShown.take(14), catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins, railKey = "saved")
            }
        }

        // Ports found from the player's game files folder(s): games they already own that have a port. Installed
        // ports are left out (they're in the Library); ports with an approved files recipe come first.
        androidx.compose.runtime.LaunchedEffect(Unit) { games.androidports.app.GameFiles.rescanIfStale(context) }
        val filesIndex = games.androidports.app.GameFiles.index
        val filesFolder = games.androidports.app.GameFiles.folderName
        val fromFiles by androidx.compose.runtime.produceState(emptyList<games.androidports.core.Game>(), catalog, filesIndex, state.settings.installed) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                games.androidports.core.findPortsFromFiles(catalog.games, filesIndex)
                    .filter { it.game.id !in state.settings.installed }
                    .sortedWith(compareByDescending<games.androidports.core.FoundPort> { it.sure }.thenByDescending { it.game.stats.popularity })
                    .map { it.game }
            }
        }
        if (filesFolder == null) {
            val pickFiles = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
            ) { uri -> if (uri != null) games.androidports.app.GameFiles.setFolder(context, uri) }
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CardShape).background(CardBg).padFocus(CardShape)
                    .clickable { pickFiles.launch(null) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Find ports for games you own", fontWeight = FontWeight.SemiBold)
                    Text("Choose the folder with your game files and PORTAL lists the ports that can use them.", fontSize = 12.sp, color = Muted)
                }
                Text("›", fontSize = 18.sp, color = Muted)
            }
        } else if (fromFiles.isNotEmpty()) {
            GameRail("Ports For Your Game Files", fromFiles.take(20), catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins, railKey = "fromFiles")
        }

        // Suggested ports (hide with the X; Settings → Navigate brings it back). Right after hiding, an Undo bar takes
        // its place until the user leaves this page.
        var justHid by remember { androidx.compose.runtime.mutableStateOf(false) }
        if (justHid && !state.settings.showSuggested) {
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(SitePurple.copy(alpha = 0.22f), accent.copy(alpha = 0.14f))))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Suggested ports hidden", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    "Undo", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).padFocus(RoundedCornerShape(50))
                        .clickable { justHid = false; onShowSuggested() }.padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }
        if (state.settings.showSuggested && suggested.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Suggested For Your Device", Modifier.weight(1f))
                    androidx.compose.material3.IconButton(onClick = { justHid = true; onHideSuggested() }, modifier = Modifier.size(32.dp)) {
                        Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Hide suggested ports", tint = Muted, modifier = Modifier.size(18.dp))
                    }
                }
                GameRail(null, suggested, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins, railKey = "suggested")
            }
        }

        // For You: based on the systems and genres the user picked.
        if (forYou.isNotEmpty()) {
            GameRail("For You", forYou, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins)
        }

        // Runs well on this device
        GameRail("Reported to run well on devices like yours", runsWell, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins)
        InterestsCard(catalog, favSystems, favGenres, favPersp, onInterests)

        // Shortcut
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CardShape).background(CardBg).padFocus(CardShape).clickable(onClick = onOpenSettings).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = null, tint = Muted)
            Column(Modifier.weight(1f)) {
                Text("Settings", fontWeight = FontWeight.SemiBold)
                Text("Theme, layout, background and help", fontSize = 12.sp, color = Muted)
            }
            Text("›", fontSize = 18.sp, color = Muted)
        }
        RecentHandRail(catalog)
    }
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier, onClick: (() -> Unit)?) {
    Column(
        modifier.clip(CardShape).background(CardBg)
            .then(if (onClick != null) Modifier.padFocus(CardShape).clickable(onClick = onClick) else Modifier)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = color)
        Text(label, fontSize = 11.sp, color = Muted, maxLines = 1)
    }
}

@Composable
private fun GameRail(
    title: String?,
    games: List<games.androidports.core.Game>,
    catalog: games.androidports.core.Catalog,
    saved: Set<String>,
    onOpen: (String) -> Unit,
    onToggleSaved: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    /** Hearts changed a moment ago: those ports get the "Saved!" / "Removed" cover with Undo. */
    pins: HeartPins? = null,
    /** Which rail this is: the cover only shows in the rail the heart was changed from. */
    railKey: String = title ?: "",
) {
    if (games.isEmpty()) return
    val changes = pins?.changes(saved).orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let { SectionTitle(it, Modifier.padding(horizontal = 16.dp)) }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(games, key = { it.id }) { g ->
                Box(Modifier.animateItem()) {
                    GameCard(
                        game = g,
                        imageUrl = catalog.imageUrl(g.cover),
                        saved = g.id in saved,
                        onToggleSaved = { pins?.origins?.set(g.id, railKey); onToggleSaved(g.id) },
                        onClick = { onOpen(g.id) },
                        // Remembered so the controller's Save button counts as changing the heart from this rail.
                        onFocusChanged = { f -> if (f) { onFocusedGame(g.id); pins?.focused = g.id to railKey } },
                        modifier = Modifier.width(112.dp),
                    )
                    val change = changes[g.id]?.takeIf { pins?.originOf(g.id) == railKey }
                    SavedCover(
                        visible = change != null && change == (g.id in saved), saved = change ?: true,
                        onUndo = { pins?.undo(g.id); onToggleSaved(g.id) }, modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

/**
 * Hearts toggled a moment ago, kept for a few seconds so the port stays put with an Undo on it.
 * [changes] also reports a toggle made this very frame, so the rail never flickers before the pin lands.
 */
internal class HeartPins {
    /** Game id -> (when, saved now). */
    val pinned = androidx.compose.runtime.mutableStateMapOf<String, Pair<Long, Boolean>>()
    internal var last: Set<String>? = null
    private val undoing = mutableSetOf<String>()
    /** Which rail each heart was changed from (its cover shows only there). */
    val origins = HashMap<String, String>()
    /** The card that last had the controller's highlight, and its rail. */
    var focused: Pair<String, String>? = null

    fun originOf(id: String): String? = origins[id] ?: focused?.takeIf { it.first == id }?.second

    fun changes(favorites: Set<String>): Map<String, Boolean> {
        val out = pinned.mapValues { it.value.second }.toMutableMap()
        val prev = last ?: return out
        (favorites - prev).forEach { if (it !in undoing) out[it] = true else out.remove(it) }
        (prev - favorites).forEach { if (it !in undoing) out[it] = false else out.remove(it) }
        return out
    }

    /** The next toggle of [id] is an undo: drop its cover instead of showing the opposite one. */
    fun undo(id: String) { undoing += id; pinned.remove(id); origins.remove(id) }

    /** Ends every cover at once (on refresh). */
    fun clear() { pinned.clear(); origins.clear() }

    internal fun settle(favorites: Set<String>) {
        val prev = last
        last = favorites
        if (prev == null || prev == favorites) return
        val now = System.currentTimeMillis()
        val flipped = (favorites - prev) + (prev - favorites)
        flipped.forEach { id ->
            if (undoing.remove(id)) {
                pinned.remove(id)
            } else {
                pinned[id] = now to (id in favorites)
            }
        }
    }
}

@Composable
internal fun rememberHeartPins(favorites: Set<String>): HeartPins {
    val pins = remember { HeartPins() }
    androidx.compose.runtime.SideEffect { pins.settle(favorites) }
    androidx.compose.runtime.LaunchedEffect(pins.pinned.size) {
        while (pins.pinned.isNotEmpty()) {
            kotlinx.coroutines.delay(400)
            val now = System.currentTimeMillis()
            pins.pinned.entries.filter { now - it.value.first > 3150 }.map { it.key }.forEach { pins.pinned.remove(it); pins.origins.remove(it) }
        }
    }
    return pins
}

/** Dims the cover with a heart that pops in, "Saved!" (or an empty heart and "Removed") and an Undo button. */
@Composable
private fun SavedCover(visible: Boolean, saved: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedVisibility(
        visible, modifier,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)),
    ) {
        val pop = remember { androidx.compose.animation.core.Animatable(0.5f) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            pop.animateTo(1.18f, androidx.compose.animation.core.tween(140))
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 420f))
        }
        Column(
            Modifier.fillMaxSize().padding(4.dp).clip(CardShape).background(Color.Black.copy(alpha = 0.62f)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                if (saved) Icons.Filled.Favorite else ApIcons.FavoriteBorder, contentDescription = null,
                tint = if (saved) Color(0xFFF081CF) else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(34.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
            )
            Text(if (saved) "Saved!" else "Removed", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            Text(
                "Undo", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f))
                    .padFocus(RoundedCornerShape(50)).clickable(onClick = onUndo).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Storage as a bar: the used part fills in the pink/purple gradient (turning amber, then red, as space runs out),
 * with the free amount beside it.
 */
@Composable
private fun StorageBar(free: Long, total: Long?) {
    val fmt: (Long) -> String = { games.androidports.app.formatStorage(it) }
    if (total == null || total <= 0) {
        SpecLine(ApIcons.Ram, "${fmt(free)} free", 12)
        return
    }
    val used = (1f - free.toFloat() / total).coerceIn(0f, 1f)
    val fill = when {
        used > 0.95f -> Brush.horizontalGradient(listOf(Color(0xFFF87171), Color(0xFFDC2626)))
        used > 0.85f -> Brush.horizontalGradient(listOf(SiteAmber, Color(0xFFF97316)))
        else -> ButtonBrush
    }
    val shown by androidx.compose.animation.core.animateFloatAsState(used, androidx.compose.animation.core.tween(700), label = "storage")
    Column(Modifier.padding(top = 4.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Storage", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.weight(1f))
            Text("${fmt(free)} free of ${fmt(total)}", fontSize = 11.sp, color = Muted)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(LocalAp.current.tagBg)) {
            Box(Modifier.fillMaxWidth(shown).height(8.dp).clip(RoundedCornerShape(50)).background(fill))
        }
    }
}

/**
 * The view switch (Cover Flow, Depth Stream, Blades, Channel Row, List, Grid). Folded down to just the current view's
 * button when not in use, with the others peeking out behind it as a little stack; it opens out (the others sliding in
 * beside it) when tapped or when the controller selector reaches it, and folds back after a pick, a tap elsewhere, or
 * once the selector leaves.
 */
@Composable
private fun LibraryViewSwitch(current: games.androidports.app.LibraryView, onPick: (games.androidports.app.LibraryView) -> Unit) {
    val ap = LocalAp.current
    val pill = RoundedCornerShape(50)
    var touchOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    var focusedIn by remember { androidx.compose.runtime.mutableStateOf(false) }
    val expanded = touchOpen || focusedIn
    val f by androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f, visibilityThreshold = 0.001f), label = "viewSwitch",
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var collapseJob by remember { androidx.compose.runtime.mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Touch: a tap anywhere else folds it back.
    var bounds by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    androidx.compose.runtime.DisposableEffect(touchOpen) {
        if (!touchOpen) return@DisposableEffect onDispose { }
        val listener: (androidx.compose.ui.geometry.Offset) -> Unit = { p -> if (bounds?.contains(p) == false) touchOpen = false }
        ToolbarSignals.downListeners += listener
        onDispose { ToolbarSignals.downListeners -= listener }
    }
    val views = games.androidports.app.LibraryView.entries
    Row(
        Modifier
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            // The stack behind the folded button: two same-size pills peeking out to the right, fading as it opens.
            .drawBehind {
                val k = 1f - f
                if (k <= 0.01f) return@drawBehind
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                // The same size as the button itself (inside the switch's 2dp rim), in a solid dark shade (the
                // switch's own see-through fill read as light grey here).
                val inset = 2.dp.toPx()
                val pillSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                val shade = if (ap.dark) Color(0xFF1C1629) else Color(0xFF3A3346)
                listOf(2 to 0.55f, 1 to 0.85f).forEach { (i, a) ->
                    val dx = 5.dp.toPx() * i * k
                    val tl = androidx.compose.ui.geometry.Offset(inset + dx, inset)
                    drawRoundRect(shade.copy(alpha = a * k), topLeft = tl, size = pillSize, cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillSize.height / 2f))
                    drawRoundRect(
                        ap.outline.copy(alpha = 0.5f * a * k), topLeft = tl, size = pillSize, cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillSize.height / 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()),
                    )
                }
            }
            .clip(pill).background(ap.tagBg).padding(2.dp)
            .onFocusChanged { st ->
                collapseJob?.cancel()
                if (st.hasFocus) focusedIn = true
                else if (focusedIn) collapseJob = scope.launch { kotlinx.coroutines.delay(350); focusedIn = false }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        views.forEach { v ->
            val sel = v == current
            // The other views slide in and out beside the current one.
            val w = if (sel) 1f else f
            if (sel || w > 0.001f) Box(
                Modifier
                    .layout { m, c ->
                        val pl = m.measure(c)
                        layout((pl.width * w).toInt(), pl.height) { pl.place(0, 0) }
                    }
                    .clipToBounds()
                    .graphicsLayer { alpha = w }
                    .clip(pill).background(if (sel) ButtonBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .padFocus(pill)
                    .clickable {
                        when {
                            !expanded -> touchOpen = true
                            sel -> touchOpen = false
                            else -> { onPick(v); touchOpen = false }
                        }
                    }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (v) {
                    games.androidports.app.LibraryView.CoverFlow -> CoverFlowIcon(if (sel) Color.White else ap.muted)
                    games.androidports.app.LibraryView.DepthStream -> DepthStreamIcon(if (sel) Color.White else ap.muted)
                    games.androidports.app.LibraryView.Blades -> BladesIcon(if (sel) Color.White else ap.muted)
                    games.androidports.app.LibraryView.ChannelRow -> ChannelRowIcon(if (sel) Color.White else ap.muted)
                    games.androidports.app.LibraryView.List -> Icon(ApIcons.ViewList, v.label, tint = if (sel) Color.White else ap.muted, modifier = Modifier.size(16.dp))
                    games.androidports.app.LibraryView.Grid -> Icon(ApIcons.GridView, v.label, tint = if (sel) Color.White else ap.muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** Degrees between neighbouring covers on the cover flow ring. */
/** Classic cover flow: how far the first side cover sits from the front one, and how tightly the stacks pack (× cover width). */
private const val FLOW_FIRST_GAP = 0.74f
private const val FLOW_STACK_GAP = 0.2f
/** How far side covers turn toward the middle, and their size. */
private const val FLOW_ANGLE = 62f
/** Height of the floor reflection under each cover, as a share of the cover's width. */
private const val FLOW_REFLECT = 0.16f
/** Room above each cover in the cover flow, for the selector outline. */
private val FLOW_TOP_ROOM = 5.dp
private const val FLOW_SIDE_SCALE = 0.66f
private val EdgeFade = Brush.horizontalGradient(0f to Color.Transparent, 0.16f to Color.Black, 0.84f to Color.Black, 1f to Color.Transparent)

/** Three cards, the middle one in front: the cover flow symbol. */
@Composable
private fun CoverFlowIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 20.dp, height = 16.dp)) {
        val h = size.height
        val w = size.width
        drawRoundRect(tint.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(0f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.3f, h * 0.6f), androidx.compose.ui.geometry.CornerRadius(2f))
        drawRoundRect(tint.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(w * 0.7f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.3f, h * 0.6f), androidx.compose.ui.geometry.CornerRadius(2f))
        drawRoundRect(tint, androidx.compose.ui.geometry.Offset(w * 0.25f, 0f), androidx.compose.ui.geometry.Size(w * 0.5f, h), androidx.compose.ui.geometry.CornerRadius(2f))
    }
}

/**
 * Classic cover flow, like the old iPod: the front cover faces you with a mirror reflection under it, and the others
 * stand angled in two tight stacks on either side. A fast swipe flips through several covers and eases to a stop; the
 * covers tilt a little with the phone (or a controller's motion sensor). Tap the front cover for its page, or use the
 * buttons.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CoverFlow(games: List<games.androidports.core.Game>, catalog: games.androidports.core.Catalog, installed: Map<String, String>, onOpenGame: (String) -> Unit) {
    val updates = PortUpdates.available
    // Opened from the grid or list: starts on the port that was highlighted (or at the top of the view), not the first.
    val padNow = LocalGamepadConnected.current
    val topClear = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
    val startAt = remember { LibraryFocus.startFor(games, padNow, topClear).also { LibraryFocus.tops.clear() } }
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startAt) { games.size }
    // The game to come back to. The list can arrive or fill in a moment after the page: until you move, keep going
    // back to that game.
    val remembered = remember { LibraryFocus.last }
    androidx.compose.runtime.LaunchedEffect(games) {
        if (pager.currentPage != startAt) return@LaunchedEffect
        games.indexOfFirst { it.id == remembered }.takeIf { it >= 0 && it != pager.currentPage }?.let { pager.scrollToPage(it) }
    }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    // Spotlight (F4): a big front cover, sized to the screen so the name and buttons fit under it without scrolling.
    // Landscape with the dock at the bottom puts the name and buttons beside the flow instead, clear of the dock.
    val dockBelow = landscape && LocalToolbarInTopBar.current
    // Very wide screens (21:9 and up) with the dock at the bottom: the name and buttons sit on the left instead.
    val infoLeft = dockBelow && config.screenWidthDp.toFloat() / config.screenHeightDp >= 2.1f
    val reserve = DockClearance
    val coverW = if (landscape) {
        if (dockBelow) {
            // Name and buttons beside the flow: the flow takes the height between the bars.
            val avail = config.screenHeightDp.dp - LibraryChrome.topBar - LibraryChrome.tabsRow - (reserve - 16.dp)
            (avail / (4.1f / 3f + FLOW_REFLECT + 0.03f) * 1.1f).coerceIn(132.dp, 253.dp)
        } else {
            // Name and buttons in one line under the flow, tucked up over the reflection. Sized from what's really
            // stacked up (cover, the part of the reflection that shows, that line, and a margin at the bottom edge), so
            // the buttons always fit on screen, 16:9 included.
            val infoLine = 50.dp
            val avail = config.screenHeightDp.dp - LibraryChrome.topBar - LibraryChrome.tabsRow - infoLine - 20.dp - FLOW_TOP_ROOM
            (avail / (4.1f / 3f + FLOW_REFLECT * 0.4f)).coerceIn(120.dp, 253.dp)
        }
    } else (config.screenWidthDp.dp * 0.506f).coerceIn(165.dp, 242.dp)
    // Centred on the flow's real width (not the screen's), so the front cover lines up with the title and buttons
    // under it in landscape too.
    var flowWidth by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val flowDensity = androidx.compose.ui.platform.LocalDensity.current
    val side = ((if (flowWidth > 0) with(flowDensity) { flowWidth.toDp() } else config.screenWidthDp.dp) - coverW).div(2).coerceAtLeast(16.dp)
    // Read only inside drawing/layer blocks (never during composition), so the motion sensor redraws the covers
    // without recomposing the whole flow many times a second.
    val tiltState = rememberTilt()
    // Momentum: a quick flick travels up to 6 covers, decelerating naturally before it snaps.
    val fling = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
        state = pager,
        pagerSnapDistance = androidx.compose.foundation.pager.PagerSnapDistance.atMost(6),
        // A soft, unhurried settle at the end of a flick instead of a sudden stop.
        decayAnimationSpec = androidx.compose.animation.core.exponentialDecay<Float>(frictionMultiplier = 0.7f),
        snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 110f),
    )
    // Controller: with the front cover highlighted, D-pad left/right steps one cover (the highlight stays on the
    // front cover), and circling the right stick spins the flow: clockwise to the right, anticlockwise to the left.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val requesters = remember { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
    var flowFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    // Where the flow is heading: starts on the game it opened on (it started at 0, so the mover below glided every
    // freshly opened flow back to the first game).
    var aim by remember { androidx.compose.runtime.mutableIntStateOf(startAt) }
    val haptics = LocalHaptics.current
    val confirmKey = LocalPadMap.current.button(PadAction.Confirm).key
    // One long-running mover glides the flow toward [aim] and keeps its speed when the aim moves on again, so spinning
    // the stick fast never restarts the animation from a standstill (that was the stalling, "scrolling in place" feel).
    var moving by remember { androidx.compose.runtime.mutableStateOf(false) }
    fun stepTo(target: Int) {
        val t = target.coerceIn(0, (games.size - 1).coerceAtLeast(0))
        if (t == aim && !moving && t == pager.currentPage) return
        if (t == aim) return
        aim = t
        haptics?.perform(Haptic.Tick)
    }
    androidx.compose.runtime.LaunchedEffect(pager) {
        var vel = 0f
        while (true) {
            androidx.compose.runtime.snapshotFlow { aim }
                .first { kotlin.math.abs(it - (pager.currentPage + pager.currentPageOffsetFraction)) > 0.001f }
            moving = true
            try {
                pager.scroll {
                    var last = androidx.compose.runtime.withFrameNanos { it }
                    while (true) {
                        val now = androidx.compose.runtime.withFrameNanos { it }
                        val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                        last = now
                        val pagePx = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat().coerceAtLeast(1f)
                        val pos = pager.currentPage + pager.currentPageOffsetFraction
                        val diff = aim - pos
                        if (kotlin.math.abs(diff) < 0.003f && kotlin.math.abs(vel) < 0.05f) { scrollBy(diff * pagePx); vel = 0f; break }
                        // A near-critically damped spring, with a speed limit high enough for very fast spins.
                        val k = 240f
                        val acc = k * diff - 2f * kotlin.math.sqrt(k) * 0.92f * vel
                        vel = (vel + acc * dt).coerceIn(-45f, 45f)
                        scrollBy(vel * dt * pagePx)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Something else is moving the flow (a finger, or the pager's own fling or snap): stop, wait for it to
                // finish, and start again from wherever it leaves the flow. Waiting matters: retrying straight away
                // while the flow was still mid-move spun this loop without ever pausing, which froze the app.
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                vel = 0f
                androidx.compose.runtime.snapshotFlow { pager.isScrollInProgress }.first { !it }
                aim = pager.currentPage
            }
            // Never go round again without at least one frame in between.
            androidx.compose.runtime.withFrameNanos { }
            moving = false
        }
    }
    val stickHandler = remember {
        object {
            var last = Float.NaN
            var turned = 0f
            fun move(x: Float, y: Float): Boolean {
                val mag = kotlin.math.hypot(x, y)
                if (mag < 0.5f) { last = Float.NaN; turned = 0f; return mag > 0.15f }
                // Screen y points down, so the angle grows clockwise.
                val a = kotlin.math.atan2(y, x)
                if (!last.isNaN()) {
                    var d = a - last
                    if (d > Math.PI) d -= (2 * Math.PI).toFloat()
                    if (d < -Math.PI) d += (2 * Math.PI).toFloat()
                    turned += d
                    val step = (Math.PI / 3).toFloat() // a sixth of a circle per cover
                    while (turned > step) { turned -= step; stepTo((if (moving) aim else pager.currentPage) + 1) }
                    while (turned < -step) { turned += step; stepTo((if (moving) aim else pager.currentPage) - 1) }
                }
                last = a
                return true
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(flowFocused) {
        val h: (Float, Float) -> Boolean = { x, y -> stickHandler.move(x, y) }
        if (flowFocused) { if (!moving) aim = pager.currentPage; PadInput.rightStick = h }
        // The left stick leans toward left/right here, so a slightly angled push doesn't drop out of the flow.
        PadInput.horizontalBias = flowFocused
        // The corner hint card shows D-pad and right-stick hints while the flow has the highlight.
        PageHints.coverFlow = flowFocused
        onDispose { if (PadInput.rightStick === h) PadInput.rightStick = null; PageHints.coverFlow = false; PadInput.horizontalBias = false }
    }
    // X = Favorite for the front cover while the flow has the highlight.
    androidx.compose.runtime.LaunchedEffect(flowFocused, pager.currentPage, games) {
        // The front cover is also where the grid or list would pick up from (once you've moved, or when it's the game
        // you were on: a tab without that game doesn't make the Library forget it).
        val front = games.getOrNull(pager.currentPage)
        if (front != null && (pager.currentPage != startAt || front.id == remembered || remembered == null)) LibraryFocus.last = front.id
        if (flowFocused) LibraryFocus.id = games.getOrNull(pager.currentPage)?.id
        else if (games.any { it.id == LibraryFocus.id }) LibraryFocus.id = null
    }
    // The name, developer, status and buttons for the front cover: under the flow, or (landscape with the dock at the
    // bottom) in a panel beside it.
    val info: @Composable (Boolean) -> Unit = { beside ->
        val cur = games.getOrNull(pager.currentPage)
        if (cur != null) {
            // With the controller on the cover flow, the name lights up (instead of an outline round the cover).
            // The title keeps its normal colour when the selector is on it (the selector itself shows where it is).
            val nameColor = LocalAp.current.text
            Column(
                Modifier.padding(horizontal = if (beside) 4.dp else 24.dp)
                    // Tucked up over the bottom of the (faded) reflection, closer to the cover.
                    .then(if (beside) Modifier else Modifier.pullUp(coverW * FLOW_REFLECT * 0.6f + 6.dp)),
                horizontalAlignment = if (beside) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!beside && landscape) {
                    // Landscape, under the flow: everything on one line (name, developer, status, buttons), so it all
                    // fits under the covers on 16:9 screens. A long name gives way first, so the buttons always show.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(cur.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = nameColor, modifier = Modifier.weight(1f, fill = false))
                        cur.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp)) }
                        statusLabel(cur)?.let { (label, color) -> StatusPill(label, color, slot = "library") }
                        PlayDetails(installed[cur.id], { onOpenGame(cur.id) }, update = if (cur.id in updates) cur else null, game = cur)
                    }
                } else Text(cur.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = if (beside) 3 else 1, overflow = TextOverflow.Ellipsis, color = nameColor)
                val dev: @Composable () -> Unit = {
                    cur.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    statusLabel(cur)?.let { (label, color) -> StatusPill(label, color, slot = "library") }
                }
                if (beside) {
                    dev()
                    PlayDetails(installed[cur.id], { onOpenGame(cur.id) }, update = if (cur.id in updates) cur else null, game = cur)
                } else if (landscape) {
                    // (Already shown above, all on one line.)
                    Unit
                } else {
                    // Portrait (narrower): developer and status on one line, the buttons under them.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { dev() }
                    PlayDetails(installed[cur.id], { onOpenGame(cur.id) }, update = if (cur.id in updates) cur else null, game = cur)
                }
            }
        }
    }
    // Beside the flow (landscape, dock at the bottom): a little narrower flow, so the panel sits closer to the cover.
    val flowModifier = if (dockBelow && !infoLeft) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth()
    val outer: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (infoLeft) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxWidth(0.34f).padding(start = 20.dp)) { info(true) }
            body()
        }
        else if (dockBelow) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { body() }
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { body() }
    }
    // A soft glow behind the front cover (the "spotlight").
    val spot = Modifier.drawBehind {
        val r = size.minDimension * 0.62f
        drawCircle(Brush.radialGradient(0f to SitePink.copy(alpha = 0.22f), 0.6f to SitePurple.copy(alpha = 0.08f), 1f to Color.Transparent, center = center, radius = r), radius = r, center = center)
    }
    outer {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = side),
            pageSize = androidx.compose.foundation.pager.PageSize.Fixed(coverW),
            pageSpacing = 0.dp,
            beyondViewportPageCount = if (Potato.on) 3 else if (landscape) 6 else 4,
            flingBehavior = fling,
            modifier = flowModifier.then(spot).height(coverW * (4.1f / 3f + FLOW_REFLECT) + FLOW_TOP_ROOM + 6.dp).blocksPageSwipes()
                .onSizeChanged { flowWidth = it.width }
                .onFocusChanged { flowFocused = it.hasFocus }
                // The flow itself holds the highlight (the covers never do), so the covers sliding past can't drop it:
                // before, the focused cover stopped being the front one mid-move and the highlight jumped away.
                .onPreviewKeyEvent { e ->
                    val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { if (down) stepTo((if (moving) aim else pager.currentPage) - 1); true }
                        androidx.compose.ui.input.key.Key.DirectionRight -> { if (down) stepTo((if (moving) aim else pager.currentPage) + 1); true }
                        confirmKey, androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.NumPadEnter -> {
                            if (down && e.nativeKeyEvent.repeatCount == 0) games.getOrNull(pager.currentPage)?.let { onOpenGame(it.id) }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                // The ring fades out towards both sides. Potato Mode skips this (drawing the whole flow into an extra
                // picture every frame is costly there): its outer covers fade out by themselves instead.
                .then(
                    if (Potato.on) Modifier else Modifier
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(EdgeFade, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        },
                ),
        ) { page ->
            val g = games[page]
            // Read the scroll position inside the layer block only, so moving the flow redraws covers without
            // recomposing them every frame.
            fun offsetNow() = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-8f, 8f)
            val near = kotlin.math.abs(pager.currentPage - page) <= 8
            // Landscape has room for two more covers on each side. Potato Mode only builds a few covers either side of
            // the front one, so there they fade out fully before the last one built (instead of popping in and out).
            val fadeFrom = if (Potato.on) (if (landscape) 2.4f else 1.6f) else if (landscape) 5.6f else 3.6f
            Box(
                Modifier.fillMaxHeight()
                    // Stacking order follows the exact scroll position (read in layout, so no recomposing): covers pass
                    // in front of each other smoothly mid-move instead of jumping when the page number changes.
                    .layout { m, c ->
                        val pl = m.measure(c)
                        layout(pl.width, pl.height) { pl.place(0, 0, zIndex = if (near) 10f - kotlin.math.abs(offsetNow()) else 0f) }
                    }
                    .graphicsLayer {
                        val o = offsetNow()
                        val a = kotlin.math.abs(o)
                        val t = a.coerceAtMost(1f)
                        val sign = if (o > 0f) 1f else if (o < 0f) -1f else 0f
                        cameraDistance = 10f * density
                        // Classic cover flow: the front cover faces you; the rest stand angled in two tight stacks, each
                        // turned toward the middle, the first one a little apart from the front.
                        val w = size.width
                        val wanted = -sign * (FLOW_FIRST_GAP * w * t + FLOW_STACK_GAP * w * (a - 1f).coerceAtLeast(0f))
                        translationX = wanted + o * w
                        val sc = 1f - (1f - FLOW_SIDE_SCALE) * t
                        scaleX = sc; scaleY = sc
                        val tilt = tiltState.value
                        rotationY = sign * FLOW_ANGLE * t - tilt.x * 5f
                        rotationX = tilt.y * 6f
                        alpha = if (a > fadeFrom + 1f) 0f else (1f - (a - fadeFrom).coerceAtLeast(0f)).coerceIn(0f, 1f)
                    }
                    // Room above the cover for the selector outline (kept small, so the flow sits higher).
                    .padding(top = FLOW_TOP_ROOM),
                contentAlignment = Alignment.TopCenter,
            ) {
                val fr = remember(page) { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.DisposableEffect(page) { requesters[page] = fr; onDispose { if (requesters[page] === fr) requesters.remove(page) } }
                // A soft glow behind the front cover while the controller is on the flow.
                val glow by androidx.compose.animation.core.animateFloatAsState(if (flowFocused && page == pager.currentPage) 1f else 0f, label = "flowGlow")
                // The selector outline on the front cover: it fades out quickly as the flow starts moving and back in
                // once the new cover has settled in front.
                // Shows as soon as the new cover is nearly in place (not only once the motion has fully stopped), with
                // a slightly longer fade.
                val settled by remember { androidx.compose.runtime.derivedStateOf { aim == pager.currentPage && kotlin.math.abs(pager.currentPageOffsetFraction) < 0.12f } }
                val ringOn = flowFocused && settled && page == pager.currentPage
                val ring by androidx.compose.animation.core.animateFloatAsState(
                    if (ringOn) 1f else 0f, androidx.compose.animation.core.tween(if (ringOn) 380 else 90), label = "flowRing",
                )
                CaseCover(
                    g, catalog, coverW, { tiltState.value }, fr, glow = { glow }, dim = { (kotlin.math.abs(offsetNow()).coerceAtMost(1f)) * 0.35f },
                    front = page == pager.currentPage, ring = { ring },
                ) { if (page == pager.currentPage) onOpenGame(g.id) }
            }
        }
        if (infoLeft) Unit else if (dockBelow) Box(Modifier.fillMaxWidth().padding(end = 16.dp)) { info(true) } else info(false)
    }
}

/**
 * A cover drawn like a game case: lightly rounded art on the front, a darker slab of depth peeking out on the side that
 * turns away from you, and a thin highlight along the spine edge. A light sheen moves with [tilt].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CaseCover(g: games.androidports.core.Game, catalog: games.androidports.core.Catalog, width: androidx.compose.ui.unit.Dp, tilt: () -> androidx.compose.ui.geometry.Offset, focus: androidx.compose.ui.focus.FocusRequester, glow: () -> Float = { 0f }, dim: () -> Float = { 0f }, front: Boolean = true, ring: () -> Float = { 0f }, onClick: () -> Unit) {
    val shape = RoundedCornerShape(3.dp)
    val ringBrush = remember { Brush.linearGradient(listOf(Color(0xFFFF4FB0), Color(0xFFA64DF0), Color(0xFF6E8BFF))) }
    val url = catalog.imageUrl(g.cover)
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    Column(Modifier.width(width)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4.1f)
                .drawWithContent {
                    val k = glow()
                    if (k > 0.01f) {
                        // A round glow that fades to nothing well inside the area drawn, so it never shows an edge.
                        val r = size.maxDimension * 0.5f + 22.dp.toPx()
                        drawCircle(
                            Brush.radialGradient(
                                0f to SitePink.copy(alpha = 0.32f * k), 0.55f to SitePurple.copy(alpha = 0.14f * k), 1f to Color.Transparent,
                                center = center, radius = r,
                            ),
                            radius = r, center = center,
                        )
                    }
                    drawContent()
                    // The controller selector, drawn like the app's own (glow, dark edge, gradient line, white core).
                    val a = ring()
                    if (a > 0.01f) {
                        val pad = 4.dp.toPx()
                        val tl = androidx.compose.ui.geometry.Offset(-pad, -pad)
                        val sz = androidx.compose.ui.geometry.Size(size.width + pad * 2, size.height + pad * 2)
                        val cr = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx())
                        fun stroke(b: Brush, alpha: Float, w: androidx.compose.ui.unit.Dp) =
                            drawRoundRect(b, tl, sz, cr, alpha = alpha, style = androidx.compose.ui.graphics.drawscope.Stroke(w.toPx()))
                        stroke(ringBrush, 0.21f * a, 9.dp)
                        stroke(androidx.compose.ui.graphics.SolidColor(Color.Black), 0.5f * a, 5.5.dp)
                        stroke(ringBrush, a, 3.dp)
                        stroke(androidx.compose.ui.graphics.SolidColor(Color.White), 0.9f * a, 1.dp)
                    }
                }
                .clip(shape)
                .background(Color(0x33000000))
                // No selector outline here: it couldn't keep up with covers flying past. The cover flow shows the
                // highlight its own way (the game's name lights up under it).
                .focusRequester(focus)
                // The flow holds the highlight, not the covers (taps still work).
                .focusProperties { canFocus = false }
                // Tap opens it; touch and hold adds it to (or takes it off) Favorites.
                .combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                    onClick = onClick,
                    onLongClick = { toggleLibraryFavorite(context, haptics, g.id) },
                ),
        ) {
            CoverImage(g, url, contentDescription = g.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // Covers off to the side are a little darker than the one in front, and every cover has a thin light edge.
            Box(Modifier.fillMaxSize().drawBehind {
                val d = dim()
                if (d > 0.005f) drawRect(Color.Black.copy(alpha = d))
                drawRoundRect(Color.White.copy(alpha = 0.15f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            })
            // (No star on the cover-flow covers: favourites are set from the list and grid views.)
            // A light sheen that moves with the tilt (not in Potato Mode, where nothing tilts).
            if (!Potato.on) Box(
                Modifier.fillMaxSize().drawBehind {
                    val tilt = tilt()
                    val strength = (kotlin.math.abs(tilt.x) + kotlin.math.abs(tilt.y)).coerceAtMost(1f)
                    val shift = (tilt.y - tilt.x) * 0.5f
                    val cx = size.width * (0.5f + shift)
                    drawRect(
                        Brush.linearGradient(
                            0f to Color.Transparent,
                            0.45f to Color.White.copy(alpha = 0.04f + 0.18f * strength),
                            0.55f to Color.White.copy(alpha = 0.02f + 0.08f * strength),
                            1f to Color.Transparent,
                            start = androidx.compose.ui.geometry.Offset(cx - size.width, 0f),
                            end = androidx.compose.ui.geometry.Offset(cx + size.width, size.height),
                        ),
                    )
                },
            )
        }
        // The mirror-floor reflection under each cover, fading out (not in Potato Mode: it's a second picture per cover).
        if (!Potato.on) Box(
            Modifier.padding(top = 2.dp).fillMaxWidth().height(width * FLOW_REFLECT)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(ReflectionFade, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                },
        ) {
            // The full cover, flipped upside down; only its top (the cover's bottom edge) shows inside this strip.
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true).width(width).aspectRatio(3f / 4.1f)
                    .graphicsLayer { scaleY = -1f; alpha = 0.5f * (1f - dim()) },
            )
        }
    }
}

private val ReflectionFade = Brush.verticalGradient(0f to Color.Black, 0.8f to Color.Transparent)

/** Moves this element up by [by], taking that much less room (so what follows moves up too). */
private fun Modifier.pullUp(by: androidx.compose.ui.unit.Dp): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    val px = by.roundToPx().coerceAtMost(p.height)
    layout(p.width, p.height - px) { p.place(0, -px) }
}

/** Play (launches the installed port), Details (opens its page) and, when a newer release is out, Update. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PlayDetails(pkg: String?, onDetails: () -> Unit, small: Boolean = false, update: games.androidports.core.Game? = null, game: games.androidports.core.Game? = null) {
    val context = LocalContext.current
    val uninstall = LocalUninstall.current
    // Wraps onto a second line when there isn't room (a narrow open blade), instead of cutting a button off.
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(if (small) 8.dp else 12.dp)
        // Update, then Play, then Details.
        if (update != null) UpdateButton(update, small, shape)
        if (pkg != null) {
            Box(
                Modifier.height(if (small) 28.dp else 38.dp).clip(shape).background(ButtonBrush)
                    .padFocus(shape).clickable { context.launchApp(pkg) }.padding(horizontal = if (small) 12.dp else 22.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Play", color = Color.White, fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Bold) }
        }
        Box(
            Modifier.height(if (small) 28.dp else 38.dp).clip(shape).border(1.dp, LocalAp.current.outline, shape)
                .padFocus(shape).clickable(onClick = onDetails).padding(horizontal = if (small) 10.dp else 18.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Details", fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.SemiBold) }
        // Installed ports: a small star to add it to (or take it off) the Library's Favorites.
        if (game != null && pkg != null) FavoriteStarButton(game.id, if (small) 28.dp else 38.dp, shape)
        if (game != null && pkg != null && uninstall != null) UninstallButton(if (small) 28.dp else 38.dp, shape) { uninstall(game) }
    }
}

/** A small star beside Details: filled gold while the port is one of the Library's Favorites. */
@Composable
private fun FavoriteStarButton(gameId: String, size: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape) {
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    androidx.compose.runtime.LaunchedEffect(Unit) { games.androidports.app.LibraryStore.load(context) }
    val on = gameId in games.androidports.app.LibraryStore.favorites
    Box(
        Modifier.size(size).clip(shape).border(1.dp, if (on) StarGold.copy(alpha = 0.6f) else LocalAp.current.outline, shape)
            .padFocus(shape).clickable { toggleLibraryFavorite(context, haptics, gameId) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (on) Icons.Filled.Star else ApIcons.StarBorder,
            contentDescription = if (on) "Remove from Favorites" else "Add to Favorites",
            tint = if (on) StarGold else Muted, modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** A small bin button beside Details: asks before uninstalling the port (see [UninstallDialog]). */
@Composable
private fun UninstallButton(size: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(shape).border(1.dp, LocalAp.current.outline, shape).padFocus(shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(ApIcons.Delete, contentDescription = "Uninstall", tint = Muted, modifier = Modifier.size(size * 0.5f))
    }
}

/** Opens the uninstall prompt for a port (provided by the Library page). */
private val LocalUninstall = androidx.compose.runtime.staticCompositionLocalOf<((games.androidports.core.Game) -> Unit)?> { null }

/**
 * "Uninstall <port>?" Lists the game files (only the top level of the player's Game Files folder: a disc image, or the
 * folder it sits in) this port used that no other installed port needs, so the player knows what they could clear
 * out. PORTAL doesn't delete them. Uninstall hands over to Android's own uninstaller, which asks once more.
 */
@Composable
internal fun UninstallDialog(
    game: games.androidports.core.Game,
    pkg: String,
    catalog: games.androidports.core.Catalog,
    installed: Map<String, String>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val ap = LocalAp.current
    // null while checking the folder.
    var freed by remember(game.id) { androidx.compose.runtime.mutableStateOf<List<String>?>(null) }
    var stillUsed by remember(game.id) { androidx.compose.runtime.mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(game.id) {
        val recipe = game.gameFiles
        games.androidports.app.GameFiles.load(context)
        if (recipe == null || games.androidports.app.GameFiles.folderName == null) { freed = emptyList(); return@LaunchedEffect }
        // The top-level item in the Game Files folder for each file a port's recipe found there.
        suspend fun topsFor(r: games.androidports.core.GameFilesRecipe): List<String> =
            runCatching { games.androidports.app.GameFiles.check(context, r, game.name) }.getOrDefault(emptyList())
                .filter { it.file != null && it.state != games.androidports.core.MatchState.Missing && it.state != games.androidports.core.MatchState.WrongVersion && it.state != games.androidports.core.MatchState.WrongGame }
                .mapNotNull { it.file?.path?.let(games.androidports.app.GameFiles::topOf)?.takeIf { p -> p.isNotBlank() } }
                .distinct()
        val mine = topsFor(recipe)
        val usedBy = HashMap<String, String>()
        for (other in installed.keys.filter { it != game.id }.mapNotNull(catalog::game)) {
            val r = other.gameFiles ?: continue
            for (t in topsFor(r)) if (t in mine) usedBy.putIfAbsent(t, other.name)
        }
        stillUsed = mine.filter { it in usedBy }.map { it to usedBy.getValue(it) }
        freed = mine.filter { it !in usedBy }
    }
    val name = remember(pkg) { context.appLabel(pkg) ?: game.name }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ap.sheetBg,
        title = { Text("Uninstall $name?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This removes the port from your device, including anything it saved inside the app.", color = Muted, fontSize = 13.sp)
                val f = freed
                when {
                    f == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text("Checking your game files…", fontSize = 12.sp, color = Muted)
                    }
                    f.isNotEmpty() -> {
                        Text("No longer used by any installed port:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        f.forEach { item -> GameFileLine(item) }
                        Text("They stay in your Game Files folder. Delete them yourself if you want the space back.", color = Muted, fontSize = 12.sp)
                    }
                }
                if (stillUsed.isNotEmpty()) {
                    Text("Still used by other ports:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    stillUsed.forEach { (item, by) -> GameFileLine(item, "by $by") }
                }
            }
        },
        confirmButton = {
            // A tick box first, so a stray tap (or A press) can't uninstall by accident.
            var sure by remember(pkg) { androidx.compose.runtime.mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).clickable { sure = !sure }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.Checkbox(checked = sure, onCheckedChange = null, modifier = Modifier.focusProperties { canFocus = false })
                Text("Do it!", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.weight(1f).height(44.dp).clip(shape).border(1.dp, ap.outline, shape).padFocus(shape).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancel", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                Box(
                    Modifier.weight(1f).height(44.dp).clip(shape).background(Color(0xFFDC2626).copy(alpha = if (sure) 1f else 0.35f)).padFocus(shape).clickable(enabled = sure) {
                        onDismiss()
                        val i = android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:$pkg"))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(i) }
                    },
                    contentAlignment = Alignment.Center,
                ) { Text("Uninstall", color = Color.White.copy(alpha = if (sure) 1f else 0.6f), fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            }
            }
        },
    )
}

@Composable
private fun GameFileLine(item: String, note: String? = null) {
    val isFile = item.contains('.')
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (isFile) "📄" else "📁", fontSize = 13.sp)
        Text(item, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        note?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * Buttons under a Library grid cover. Play and Details share a row; when an update is out, Update gets its own row
 * on top, so nothing is squeezed off the edge of a narrow cover.
 */
@Composable
private fun GridButtons(pkg: String?, onDetails: () -> Unit, update: games.androidports.core.Game?, game: games.androidports.core.Game? = null) {
    val context = LocalContext.current
    val uninstall = LocalUninstall.current
    val shape = RoundedCornerShape(8.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (pkg != null) {
                Box(
                    Modifier.weight(1f).height(28.dp).clip(shape).background(ButtonBrush)
                        .padFocus(shape).clickable { context.launchApp(pkg) },
                    contentAlignment = Alignment.Center,
                ) { Text("Play", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
            Box(
                Modifier.weight(1f).height(28.dp).clip(shape).border(1.dp, LocalAp.current.outline, shape)
                    .padFocus(shape).clickable(onClick = onDetails),
                contentAlignment = Alignment.Center,
            ) { Text("Details", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            if (game != null && pkg != null && uninstall != null) UninstallButton(28.dp, shape) { uninstall(game) }
        }
        // Update sits under Play and Details.
        if (update != null) Box(Modifier.fillMaxWidth()) { UpdateButton(update, small = true, shape = shape, fill = true) }
    }
}

/**
 * Tap opens; a long press adds the port to (or takes it off) the Library's Favorites, with a little buzz. (The star
 * buttons on the covers are gone, so this is how favourites are set from touch.)
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.favoriteOnLongPress(gameId: String, onClick: () -> Unit): Modifier = this.composed {
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    Modifier.onFocusChanged { if (it.isFocused) { LibraryFocus.id = gameId; LibraryFocus.last = gameId } else if (LibraryFocus.id == gameId) LibraryFocus.id = null }
        // Where it sits on screen, so switching to Cover Flow by touch starts at the port at the top of the view.
        .onGloballyPositioned { c -> LibraryFocus.tops[gameId] = c.positionInWindow().y; LibraryFocus.topsAt = android.os.SystemClock.elapsedRealtime() }
        .combinedClickable(
            onClick = onClick,
            onLongClick = { toggleLibraryFavorite(context, haptics, gameId) },
        )
}

/** Adds a port to (or takes it off) the Library's Favorites, with a buzz and a short message. */
internal fun toggleLibraryFavorite(context: android.content.Context, haptics: games.androidports.app.Haptics?, gameId: String) {
    val was = gameId in games.androidports.app.LibraryStore.favorites
    games.androidports.app.LibraryStore.toggleFavorite(context, gameId)
    // Just a little buzz: the star itself shows the change, so no pop-up message.
    haptics?.perform(if (was) Haptic.Tick else Haptic.Heart)
}

/** The Library port the controller is on (for X = Favorite in the corner hints). */
object LibraryFocus {
    /** The newest Recently Played game the Library has shown (a different one means a game was just played). */
    var newestSeen: String? = null

    var id by androidx.compose.runtime.mutableStateOf<String?>(null)

    /**
     * The last port highlighted with the controller, or the cover flow's front cover: where the cover flow picks up
     * when the Library comes back (from a game page, another tab...) and when switching views. Forgotten after the app
     * has been away for half an hour.
     */
    var last: String? = null
        set(v) { field = v; lastAt = android.os.SystemClock.elapsedRealtime() }
    private var lastAt = 0L

    /** Where each grid or list port last sat on screen (window y, px), and when that was. */
    val tops = HashMap<String, Float>()
    var topsAt = 0L

    /**
     * The port a newly opened Cover Flow starts on. Switching from the grid or list: with a controller the one last
     * highlighted, by touch the first port wholly in view at the top ([minTop] clears the top bar). Otherwise (coming
     * back to the Library) the front cover from last time.
     */
    fun startFor(games: List<games.androidports.core.Game>, pad: Boolean, minTop: Float): Int {
        val now = android.os.SystemClock.elapsedRealtime()
        val lastIndex = last?.takeIf { now - lastAt < 30 * 60_000L }?.let { id -> games.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
        val fromList = tops.isNotEmpty() && now - topsAt < 1_500L
        if (fromList && !pad) games.indexOfFirst { (tops[it.id] ?: -1f) >= minTop }.takeIf { it >= 0 }?.let { return it }
        return lastIndex ?: 0
    }
}

/** Star on an installed port's cover: adds it to (or takes it off) the Library's Favorites. */
@Composable
fun StarButton(gameId: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    val on = gameId in games.androidports.app.LibraryStore.favorites
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(
        modifier.size(size).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(Color(0x99000000))
            .focusProperties { canFocus = false }
            .clickable {
                haptics?.perform(if (on) Haptic.Tick else Haptic.Heart)
                scope.launch {
                    pop.animateTo(1.2f, androidx.compose.animation.core.tween(90))
                    pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f))
                }
                games.androidports.app.LibraryStore.toggleFavorite(context, gameId)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (on) "★" else "☆", color = if (on) Color(0xFFFACC15) else Color.White, fontSize = (size.value * 0.62f).sp, lineHeight = (size.value * 0.62f).sp)
    }
}

@Composable
private fun LibraryGrid(games: List<games.androidports.core.Game>, catalog: games.androidports.core.Catalog, installed: Map<String, String>, onOpenGame: (String) -> Unit, minCell: Int = 120) {
    // Exactly as many covers per row as the Games page fits at the chosen cover size (Settings > Cover Size): the same
    // side padding (12dp) and gaps (8dp), and the same rule as its grid (as many columns of at least [minCell] as fit
    // the width this grid really has). Before, slightly different padding and gaps here meant a screen right at the edge
    // (like a 640 x 480 handheld at Compact) got 4 a row on Games but 3 here.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val perRow = (((maxWidth.value - 24f) + 8f) / (minCell + 8f)).toInt().coerceIn(1, 8)
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        games.chunked(perRow).forEach { chunk ->
            // Lines each title in this row takes, so a one-line title is padded to match a two-line one beside it and
            // the Play/Details buttons line up across the row. Same for a missing developer line.
            val titleLines = remember(chunk) { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
            val rowLines = titleLines.values.maxOrNull() ?: 1
            val rowHasDev = chunk.any { !it.developer.isNullOrBlank() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEach { g ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Column(Modifier.clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).favoriteOnLongPress(g.id) { onOpenGame(g.id) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box {
                                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(10.dp)).background(Color(0x33000000)),
                                )
                                // Ready To Run / Premium / Requires Game Files sits on the art, bottom left.
                                statusLabel(g)?.let { (label, color) -> StatusPill(label, color, Modifier.align(Alignment.BottomStart).padding(5.dp), slot = "libgrid", fillAlpha = 0.36f) }
                            }
                            Text(
                                g.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                minLines = rowLines.coerceIn(1, 2),
                                onTextLayout = { r -> if (titleLines[g.id] != r.lineCount) titleLines[g.id] = r.lineCount },
                            )
                            val dev = g.developer?.takeIf { it.isNotBlank() }
                            if (dev != null || rowHasDev) Text(dev ?: " ", fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        GridButtons(installed[g.id], { onOpenGame(g.id) }, update = if (g.id in PortUpdates.available) g else null, game = g)
                    }
                }
                repeat(perRow - chunk.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    }
}

@Composable
private fun LibraryRow(g: games.androidports.core.Game, catalog: games.androidports.core.Catalog, pkg: String?, accent: Color, onOpenGame: (String) -> Unit) {
    val context = LocalContext.current
    val label = pkg?.let { context.appLabel(it) }
    // The buttons sit beside the tappable part, not inside it, so the controller can reach them.
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.weight(1f).clip(CardShape).padFocus(CardShape).favoriteOnLongPress(g.id) { onOpenGame(g.id) }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.height(56.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                g.developer?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (label == null) Text("App not found", fontSize = 12.sp, color = Muted)
                statusLabel(g)?.let { (l, color) -> StatusPill(l, color, Modifier.padding(top = 2.dp), slot = "librow") }
            }
        }
        PlayDetails(if (label != null) pkg else null, { onOpenGame(g.id) }, small = true, update = if (g.id in PortUpdates.available) g else null, game = g)
    }
}

/** Update: downloads the newest release's APK and opens the installer; shows progress while it downloads. */
@Composable
private fun UpdateButton(game: games.androidports.core.Game, small: Boolean, shape: androidx.compose.ui.graphics.Shape, fill: Boolean = false) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val states by games.androidports.app.ApkInstaller.states.collectAsState()
    val st = states[game.id]
    var finding by remember(game.id) { androidx.compose.runtime.mutableStateOf(false) }
    val label = when {
        finding -> "…"
        st is games.androidports.app.DownloadState.Running -> st.progress?.let { "${(it * 100).toInt()}%" } ?: "…"
        st is games.androidports.app.DownloadState.Ready -> "Install"
        st is games.androidports.app.DownloadState.Paused -> "Resume"
        else -> "Update"
    }
    // Like the Install button on a game's page: while the update downloads, the green fills the button from the left
    // as it goes (over a dim track); full again once it's ready to install.
    val filled = when {
        finding -> 0.06f
        st is games.androidports.app.DownloadState.Running -> st.progress ?: 0.08f
        st is games.androidports.app.DownloadState.Paused -> st.progress ?: 0.08f
        else -> 1f
    }
    val shown by androidx.compose.animation.core.animateFloatAsState(filled, label = "updateFill")
    val green = Brush.horizontalGradient(listOf(SiteGreen, Color(0xFF0E9F6E)))
    Box(
        Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).height(if (small) 28.dp else 38.dp).clip(shape)
            .background(Color(0x33808080))
            .drawBehind { drawRect(green, size = androidx.compose.ui.geometry.Size(size.width * shown, size.height)) }
            .padFocus(shape).clickable(enabled = !finding) {
                when (st) {
                    is games.androidports.app.DownloadState.Running -> games.androidports.app.ApkInstaller.pause(game.id)
                    is games.androidports.app.DownloadState.Paused -> games.androidports.app.ApkInstaller.resume(context, game.id)
                    is games.androidports.app.DownloadState.Ready ->
                        if (!games.androidports.app.ApkInstaller.installAgain(context, st.fileName)) games.androidports.app.ApkInstaller.cancel(game.id)
                    else -> {
                        finding = true
                        scope.launch {
                            val ok = PortUpdates.downloadLatest(context, game)
                            finding = false
                            if (!ok) game.links.download?.let { context.openUrl(it) }
                        }
                    }
                }
            }
            .padding(horizontal = if (small) 10.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/**
 * Your Interests: one tidy row on the User page ("3 systems · 2 genres · …"). Tapping it opens a full-screen page with
 * three drop-down sections (Systems, Genres, Perspectives); each shows what's picked and opens to the choices.
 */
@Composable
internal fun InterestsCard(
    catalog: games.androidports.core.Catalog,
    systems: Set<String>,
    genres: Set<String>,
    perspectives: Set<String>,
    onChange: (Set<String>, Set<String>, Set<String>) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp),
) {
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    val none = systems.isEmpty() && genres.isEmpty() && perspectives.isEmpty()
    fun count(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"
    Row(
        modifier.fillMaxWidth().clip(CardShape)
            .background(if (none) Brush.linearGradient(listOf(SitePink.copy(alpha = 0.18f), SitePurple.copy(alpha = 0.16f))) else Brush.linearGradient(listOf(CardBg, CardBg)))
            .padFocus(CardShape).clickable { open = true }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(ButtonBrush), contentAlignment = Alignment.Center) {
            Icon(ApIcons.Flask, null, tint = Color.White, modifier = Modifier.size(22.5.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Your Interests", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                if (none) "Tell us what you like to get For You picks."
                else listOfNotNull(count(systems.size, "system", "systems"), count(genres.size, "genre", "genres"), count(perspectives.size, "perspective", "perspectives")).joinToString(" · "),
                fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("›", fontSize = 20.sp, color = Muted)
    }
    if (open) InterestsDialog(catalog, systems, genres, perspectives, onChange) { open = false }
}

/** Systems always offered under Your Interests, whether or not a port uses them yet. */
private val ALWAYS_SYSTEMS = listOf("PlayStation 3")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun InterestsDialog(
    catalog: games.androidports.core.Catalog,
    systems: Set<String>,
    genres: Set<String>,
    perspectives: Set<String>,
    onChange: (Set<String>, Set<String>, Set<String>) -> Unit,
    onClose: () -> Unit,
) {
    val ap = LocalAp.current
    // Every system the catalog's ports use, plus a few major ones that should always be pickable even before any port
    // uses them (PlayStation 3 sits between the PlayStation 2 and 4 already here).
    val allSystems = remember(catalog) {
        val have = catalog.games.systemCounts().map { it.first }
        val extra = ALWAYS_SYSTEMS.filter { want -> have.none { it.equals(want, ignoreCase = true) } }
        (have + extra).sortedBy { systemLabel(it).lowercase() }
    }
    fun top(f: (games.androidports.core.Game) -> List<String>) = catalog.games.filter { !it.flags.delisted }.flatMap(f).filter { it.isNotBlank() }
        .distinct().sortedBy { it.lowercase() }
    val allGenres = remember(catalog) { top { it.genres } }
    val allPersp = remember(catalog) { top { it.perspectives } }
    val systemGroups = remember(allSystems) {
        allSystems.groupBy(::systemCompany).entries
            .sortedBy { COMPANY_ORDER.indexOf(it.key).let { i -> if (i < 0) 99 else i } }.map { it.key to it.value }
    }
    var tab by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val total = systems.size + genres.size + perspectives.size
    val pad = LocalPadMap.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        FocusRingHost {
            val sheet = RoundedCornerShape(24.dp)
            Column(
                Modifier.padding(16.dp).fillMaxWidth().widthIn(max = 560.dp)
                    // LB / RB (and the triggers) switch tabs, like the app's other tabbed pages.
                    .onPreviewKeyEvent { e ->
                        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val k = e.key
                        when {
                            k == pad.button(PadAction.PrevTab).key || k == pad.button(PadAction.PrevSection).key -> { tab = (tab - 1).coerceAtLeast(0); true }
                            k == pad.button(PadAction.NextTab).key || k == pad.button(PadAction.NextSection).key -> { tab = (tab + 1).coerceAtMost(2); true }
                            else -> false
                        }
                    }
                    .clip(sheet)
                    // Frosted glass: the sheet colour washed with pink and blue, a soft purple glow in the top corner
                    // and a faint bright rim.
                    .background(ap.sheetBg)
                    .background(Brush.linearGradient(listOf(SitePink.copy(alpha = 0.10f), Color(0xFF7A8CFF).copy(alpha = 0.06f), Color.Transparent)))
                    .drawBehind {
                        val r = 150.dp.toPx()
                        drawCircle(
                            Brush.radialGradient(listOf(Color(0xFFC06BFF).copy(alpha = 0.25f), Color.Transparent), center = Offset(size.width - 30.dp.toPx(), 0f), radius = r),
                            radius = r, center = Offset(size.width - 30.dp.toPx(), 0f),
                        )
                    }
                    .border(1.dp, Color.White.copy(alpha = 0.08f), sheet)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Title: the flask fills up as more is picked.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InterestFlask(total, Modifier.size(width = 34.dp, height = 41.dp), slosh = true)
                    Column {
                        GradientTitle("Your Interests", 20.sp)
                        Text(
                            if (total == 0) "Nothing picked yet" else "$total picked",
                            fontSize = 12.sp, color = Muted,
                        )
                    }
                }
                // Tabs instead of drop-downs: every choice is one tap away.
                val tabs = listOf("Systems" to systems.size, "Genres" to genres.size, "Perspectives" to perspectives.size)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(50)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    tabs.forEachIndexed { i, (name, n) ->
                        val sel = tab == i
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(50))
                                .then(if (sel) Modifier.background(ButtonBrush) else Modifier)
                                .padFocus(RoundedCornerShape(50)).clickable { tab = i }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else Muted, maxLines = 1)
                            if (n > 0) Text(" $n", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White.copy(alpha = 0.9f) else Muted)
                        }
                    }
                }
                // The chips, in one frosted card. The selector stays inside it while it scrolls.
                RingViewport(
                    Modifier.weight(1f, fill = false).heightIn(max = 420.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.04f)).border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp)),
                ) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = tab,
                        transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)).togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(100))) },
                        label = "interestTab",
                    ) { t ->
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp),
                        ) {
                            when (t) {
                                0 -> systemGroups.forEach { (company, list) ->
                                    InterestGroupLabel(company)
                                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        list.forEach { sys ->
                                            val on = sys in systems
                                            InterestChip(systemLabel(sys), on, systemTint(sys)) {
                                                onChange(if (on) systems - sys else systems + sys, genres, perspectives)
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    InterestGroupLabel("Pick any")
                                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        allGenres.forEach { g ->
                                            val on = g in genres
                                            InterestChip(g, on, null) { onChange(systems, if (on) genres - g else genres + g, perspectives) }
                                        }
                                    }
                                }
                                else -> {
                                    InterestGroupLabel("How you like to see it")
                                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        allPersp.forEach { p ->
                                            val on = p in perspectives
                                            InterestChip(p, on, null) { onChange(systems, genres, if (on) perspectives - p else perspectives + p) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (total > 0) {
                        val pill = RoundedCornerShape(50)
                        Text(
                            "Clear all", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted,
                            modifier = Modifier.clip(pill).border(1.dp, ap.outline, pill).padFocus(pill)
                                .clickable { onChange(emptySet(), emptySet(), emptySet()) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                    Box(Modifier.weight(1f))
                    GradientButton("Done", onClose)
                }
            }
        }
    }
}

@Composable
private fun InterestGroupLabel(text: String) {
    Text(text.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = Muted, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
}

/** An outlined chip that fills with [tint] (a console's own colour) or the pink-purple gradient when picked. */
@Composable
private fun InterestChip(label: String, on: Boolean, tint: Color?, onClick: () -> Unit) {
    val pill = RoundedCornerShape(50)
    val ap = LocalAp.current
    Text(
        label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        color = if (on) Color.White else ap.text,
        modifier = Modifier.clip(pill)
            .then(
                if (on) Modifier.background(if (tint != null) Brush.linearGradient(listOf(tint, tint)) else ButtonBrush)
                else Modifier.border(1.dp, ap.outline, pill),
            )
            .padFocus(pill).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/**
 * The liquid height (0 = empty, 1 = brim) that holds [amount] (0..1) of the flask's liquid, going by its shape: the
 * wide base takes a lot to cover, so the level climbs slowly through the middle of the cone and only speeds up in the
 * narrow neck.
 */
private fun flaskHeightFor(amount: Float): Float {
    // The flask's inner width at each height (40 x 48 box, liquid from y = 45 at the bottom up to y = 6 at the brim).
    fun width(y: Float) = when {
        y >= 40f -> 32f - (y - 40f) * 0.4f
        y >= 18f -> y - 8f
        else -> 10f
    }
    val steps = 78
    val dy = 39f / steps
    val cumulative = FloatArray(steps + 1)
    for (i in 1..steps) cumulative[i] = cumulative[i - 1] + width(45f - (i - 0.5f) * dy) * dy
    val want = amount.coerceIn(0f, 1f) * cumulative[steps]
    for (i in 1..steps) {
        if (cumulative[i] >= want) {
            val f = (want - cumulative[i - 1]) / (cumulative[i] - cumulative[i - 1]).coerceAtLeast(1e-4f)
            return ((i - 1) + f) / steps
        }
    }
    return 1f
}

/**
 * A conical flask that fills with sloshing pink-to-blue liquid as more interests are picked (quickly at first, more
 * slowly near the top, and by amount of liquid, so the level rises gradually through the wide middle). It drains as picks are
 * taken away.
 */
@Composable
internal fun InterestFlask(picked: Int, modifier: Modifier = Modifier, slosh: Boolean = false) {
    // How much of the flask is full, by amount of liquid (not height): slower than before, so a dozen picks fill
    // about two thirds of it and it takes 30 or so to reach the top.
    val target = flaskHeightFor(1f - kotlin.math.exp(-picked / 12f))
    val level by androidx.compose.animation.core.animateFloatAsState(
        target, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 120f), label = "flaskLevel",
    )
    val waves = androidx.compose.animation.core.rememberInfiniteTransition(label = "flaskWave")
    val phase by waves.animateFloat(
        0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(2400, easing = androidx.compose.animation.core.LinearEasing)),
        label = "flaskPhase",
    )
    val liquidTop = Color(0xFFFF5BB8)
    val liquidMid = Color(0xFFC06BFF)
    val liquidBottom = Color(0xFF7A8CFF)
    // Slosh: tip the device and the liquid's surface leans the other way to stay level, overshoots a little and
    // settles, with the waves getting choppier while it moves. A small spring run once per frame; the values are only
    // read while drawing, so nothing recomposes.
    val tiltState = if (slosh) rememberTilt(snappy = true) else null
    val lean = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val chop = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    if (tiltState != null) androidx.compose.runtime.LaunchedEffect(Unit) {
        var v = 0f
        var aim = 0f
        var last = androidx.compose.runtime.withFrameNanos { it }
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.05f)
            last = now
            // Heavy liquid that still answers straight away: the tilt goes in almost unsmoothed (it used to trail by
            // about a fifth of a second), and a firmer spring gets the surface leaning sooner, still swaying back once
            // or twice before it settles.
            val target = (tiltState.value.x * 0.75f).coerceIn(-0.6f, 0.6f)
            aim += (target - aim) * (dt / (0.03f + dt))
            val acc = 44f * (aim - lean.floatValue) - 4.4f * v
            v = (v + acc * dt).coerceIn(-3f, 3f)
            lean.floatValue += v * dt
            // Choppiness follows how fast the surface swings, then calms down.
            chop.floatValue = (chop.floatValue + kotlin.math.abs(v) * dt * 3.5f).coerceAtMost(0.8f) * (1f - dt * 1.8f)
        }
    }
    androidx.compose.foundation.Canvas(modifier) {
        // Drawn in a 40 x 48 box (neck at the top, cone out to a rounded base), scaled to fit.
        val k = minOf(size.width / 40f, size.height / 48f)
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(15f * k, 4f * k); lineTo(25f * k, 4f * k); lineTo(25f * k, 18f * k); lineTo(36f * k, 40f * k)
            quadraticTo(38f * k, 45f * k, 33f * k, 45f * k); lineTo(7f * k, 45f * k)
            quadraticTo(2f * k, 45f * k, 4f * k, 40f * k); lineTo(15f * k, 18f * k); close()
        }
        drawPath(body, Color.White.copy(alpha = 0.07f))
        clipPath(body) {
            val top = (45f - level * 39f) * k
            val slope = kotlin.math.tan(lean.floatValue)
            val extra = chop.floatValue * 3f
            val cx = 20f * k
            fun wave(offset: Float, amp: Float, color: Brush, alpha: Float) {
                // The surface: a gentle running wave on a line that leans with the tilt.
                val w = androidx.compose.ui.graphics.Path()
                val len = 20f * k
                val a = (amp + extra) * k
                val step = 1.5f * k
                var x = 0f
                fun y(x: Float) = top + (x - cx) * slope +
                    a * kotlin.math.sin(((x / (len * 2f)) + phase + offset) * 2f * Math.PI.toFloat()) * 0.5f
                w.moveTo(0f, y(0f))
                while (x <= size.width) { x += step; w.lineTo(x, y(x)) }
                w.lineTo(size.width, size.height); w.lineTo(0f, size.height); w.close()
                drawPath(w, color, alpha = alpha)
            }
            if (level > 0.005f) {
                wave(0.5f, 2.4f, Brush.linearGradient(listOf(liquidTop, liquidTop)), 0.75f)
                translate(0f, 1.5f * k) {
                    wave(0f, 2.4f, Brush.verticalGradient(listOf(liquidTop, liquidMid, liquidBottom), startY = top, endY = 45f * k), 1f)
                }
            }
            // A light streak down the glass.
            drawRoundRect(Color.White.copy(alpha = 0.18f), topLeft = Offset(9f * k, 22f * k), size = androidx.compose.ui.geometry.Size(3f * k, 18f * k), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * k))
        }
        drawPath(body, Color.White.copy(alpha = 0.75f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f * k, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawRoundRect(Color.White.copy(alpha = 0.75f), topLeft = Offset(13f * k, 2.2f * k), size = androidx.compose.ui.geometry.Size(14f * k, 3f * k), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * k))
    }
}

/** One drop-down: a header with what's picked; open, it shows every choice as a toggle chip. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InterestSection(
    title: String,
    index: Int,
    expanded: Int,
    onToggle: (Int) -> Unit,
    options: List<String>,
    picked: Set<String>,
    label: (String) -> String,
    tint: ((String) -> Color)?,
    /** Splits the chips into small labelled groups (systems by company). */
    group: ((String) -> String)? = null,
    onPicked: (Set<String>) -> Unit,
) {
    if (options.isEmpty()) return
    val ap = LocalAp.current
    val open = expanded == index
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 90f else 0f, label = "chev")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ap.tagBg)) {
        Row(
            Modifier.fillMaxWidth().padFocus(RoundedCornerShape(14.dp)).clickable { onToggle(index) }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    if (picked.isEmpty()) "Any" else picked.map(label).sorted().joinToString(", "),
                    fontSize = 12.sp, color = if (picked.isEmpty()) Muted else AccentSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (picked.isNotEmpty()) {
                Text("${picked.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(ButtonBrush).padding(horizontal = 7.dp, vertical = 2.dp))
            }
            Text("›", fontSize = 20.sp, color = Muted, modifier = Modifier.graphicsLayer { rotationZ = turn })
        }
        androidx.compose.animation.AnimatedVisibility(open) {
            val sections = remember(options, group) {
                if (group == null) listOf("" to options)
                else options.groupBy(group).entries.sortedBy { COMPANY_ORDER.indexOf(it.key).let { i -> if (i < 0) 99 else i } }.map { it.key to it.value }
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sections.forEach { (name, opts) ->
                    if (name.isNotEmpty()) Text(name.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
                    // A grid of name tiles.
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val cols = (maxWidth / 96.dp).toInt().coerceIn(3, 6)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            opts.chunked(cols).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    row.forEach { o ->
                                        val on = o in picked
                                        InterestTile(label(o), on, tint?.invoke(o), Modifier.weight(1f)) { onPicked(if (on) picked - o else picked + o) }
                                    }
                                    repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Choose this device from the catalog by hand, or go back to automatic detection. */
@Composable
fun DevicePickerDialog(
    catalog: games.androidports.core.Catalog,
    currentId: String?,
    onPick: (games.androidports.core.Handheld?) -> Unit,
    onDismiss: () -> Unit,
) {
    val ap = LocalAp.current
    var q by remember { androidx.compose.runtime.mutableStateOf("") }
    val list = remember(catalog, q) {
        val f = games.androidports.core.foldForSearch(q.trim())
        catalog.handhelds.filter { f.isBlank() || f in games.androidports.core.foldForSearch(listOfNotNull(it.company, it.name).joinToString(" ")) }
            .sortedBy { it.name.lowercase() }.take(60)
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        FocusRingHost {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(24.dp), color = ap.sheetBg, contentColor = ap.text,
                modifier = Modifier.padding(16.dp).fillMaxWidth().widthIn(max = 560.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientTitle("Which device is this?", 20.sp)
                    SearchBar(q, { q = it }, "Search devices", Modifier.fillMaxWidth())
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.forEach { h ->
                            val sel = h.id == currentId
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) Brush.linearGradient(listOf(SitePink.copy(alpha = 0.2f), SitePurple.copy(alpha = 0.2f))) else Brush.linearGradient(listOf(ap.tagBg, ap.tagBg)))
                                    .padFocus(RoundedCornerShape(12.dp)).clickable { onPick(h) }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(
                                    model = catalog.imageUrl(h.hero ?: h.images.firstOrNull()), contentDescription = null, contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).deviceBackdrop().padding(2.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(h.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(h.company, h.chipsets.firstOrNull()?.name).joinToString(" · "), fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (sel) Text("✓", color = SitePink, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (list.isEmpty()) Text("No devices match that search.", color = Muted, fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentId != null) Pill("Detect automatically", false, { onPick(null) }, compact = true)
                        Box(Modifier.weight(1f))
                        Pill("Cancel", false, onDismiss, compact = true)
                    }
                }
            }
        }
    }
}

/**
 * Library tab: a title, any available updates as a compact strip (with Update All and a friendly prompt to turn on
 * update notifications), then the installed ports as a cover flow, a list or a grid. Pull down to check for updates.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: UiState,
    onOpenGame: (String) -> Unit,
    onLibraryView: (games.androidports.app.LibraryView) -> Unit,
    modifier: Modifier = Modifier,
    device: DeviceProfile? = null,
    onToggleSaved: (String) -> Unit = {},
    onFocusedGame: (String?) -> Unit = {},
    /** Changes the apps the user added to their Play tab themselves. */
    onCustomGames: (List<String>) -> Unit = {},
) {
    val catalog = state.catalog ?: return
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Apps the user added themselves (still installed): shown like ports, with their app icon for a cover. Opening one
    // starts the app (there's no catalog page for it).
    val customAll = remember(state.settings.customGames, state.settings.installed) {
        val linked = state.settings.installed.values.toSet()
        state.settings.customGames.filter { it !in linked }.mapNotNull { pkg ->
            context.appLabel(pkg)?.let { label -> games.androidports.core.Game(id = "app:$pkg", name = label, cover = "appicon:$pkg") }
        }
    }
    // Ports and added apps together, with the app each one opens.
    val installedMap = remember(state.settings.installed, customAll) { state.settings.installed + customAll.associate { it.id to it.id.removePrefix("app:") } }
    val installedAll = remember(catalog, state.settings.installed, customAll) {
        (state.settings.installed.keys.mapNotNull(catalog::game) + customAll).sortedBy { it.name.lowercase() }
    }
    val openGame: (String) -> Unit = { id ->
        if (id.startsWith("app:")) context.launchApp(id.removePrefix("app:")) else onOpenGame(id)
    }
    var addingGames by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (addingGames) AddGamesPicker(
        added = state.settings.customGames,
        linked = state.settings.installed.values.toSet(),
        onToggle = { pkg -> onCustomGames(if (pkg in state.settings.customGames) state.settings.customGames - pkg else state.settings.customGames + pkg) },
        onDismiss = { addingGames = false },
    )
    remember { games.androidports.app.LibraryStore.load(context) }
    // The saved update results, in case the Library opens before the app's own start-up load has run.
    remember { games.androidports.app.PortUpdates.load(context) }
    // On the Library, the updates listed count as seen: the green dot on the Library tab goes until a new one shows up.
    val updatesNow = games.androidports.app.PortUpdates.available.toMap()
    androidx.compose.runtime.LaunchedEffect(updatesNow) {
        kotlinx.coroutines.delay(900)
        games.androidports.app.PortUpdates.markSeen(context)
    }
    // Sub-pages: Installed (everything), Favorites (starred), Recent (launched from the app, newest first) and, only
    // while updates are out, Updates (just the ports with one).
    var libTab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val updatesTabFor = PortUpdates.available
    val withUpdatesTab = installedAll.filter { it.id in updatesTabFor }
    val libTabs = listOf("Installed", "Favorites", "Recents") + if (withUpdatesTab.isNotEmpty()) listOf("Updates (${withUpdatesTab.size})") else emptyList()
    // The Updates tab goes away once they're all installed: back to Installed.
    if (libTab > libTabs.lastIndex) libTab = 0
    val favs = games.androidports.app.LibraryStore.favorites
    val played = games.androidports.app.LibraryStore.played
    val mine = remember(installedAll, libTab, favs, played, withUpdatesTab) {
        when (libTab) {
            1 -> installedAll.filter { it.id in favs }
            2 -> installedAll.mapNotNull { g -> installedMap[g.id]?.let { played[it] }?.let { g to it } }
                .sortedByDescending { it.second }.map { it.first }
            3 -> withUpdatesTab
            else -> installedAll
        }
    }
    SwipeTabsHandler { d -> val n = libTab + d; if (n in libTabs.indices) { libTab = n; true } else false }
    // LT / RT (Previous / Next section, by default) step through Installed, Favorites and Recently Played from
    // anywhere on the page, cover flow included.
    val libTabCount = libTabs.size
    // (Claimed again on every recomposition, so nothing else on screen can be left holding the triggers.)
    val libTrigger = remember { arrayOfNulls<(Int) -> Boolean>(1) }
    // Wraps round: LT on Installed goes to the last tab (Recent, or Updates), RT on the last one back to Installed.
    val tabCountNow = androidx.compose.runtime.rememberUpdatedState(libTabCount)
    if (libTrigger[0] == null) libTrigger[0] = { d -> val c = tabCountNow.value; libTab = ((libTab + d) % c + c) % c; true }
    androidx.compose.runtime.SideEffect { PageHints.trigger = libTrigger[0] }
    androidx.compose.runtime.DisposableEffect(Unit) {
        PageHints.trigger = libTrigger[0]
        onDispose { if (PageHints.trigger === libTrigger[0]) PageHints.trigger = null }
    }
    RegisterTabStrip(TabStrip(libTabs, libTab, { libTab = it }))
    // L3 hint (Refresh) in the corner card while this page is up.
    // (No L3 Refresh hint here: the Library checks for updates by itself.) Leaving the page forgets its highlighted port.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { LibraryFocus.id = null } }
    val updates = PortUpdates.available
    var refreshing by remember { androidx.compose.runtime.mutableStateOf(false) }
    // Opening the Library after a while away (or for the first time after setting up): check for updates, with the
    // refresh spinner showing while it does.
    androidx.compose.runtime.LaunchedEffect(installedAll.isNotEmpty()) {
        if (installedAll.isNotEmpty() && PortUpdates.isStale(context)) {
            refreshing = true
            runCatching { PortUpdates.checkAll(context) }
            refreshing = false
        }
    }
    val pins = rememberHeartPins(state.favorites)
    val withUpdates = installedAll.filter { it.id in updates }
    val refresh: () -> Unit = {
        pins.clear()
        if (!refreshing) {
            refreshing = true
            scope.launch {
                runCatching { PortUpdates.refreshNow(context) }
                refreshing = false
            }
        }
    }
    // The controller's Refresh button does the same as pulling down here: checks for port updates.
    androidx.compose.runtime.DisposableEffect(Unit) {
        PadInput.pageRefresh = refresh
        onDispose { if (PadInput.pageRefresh === refresh) PadInput.pageRefresh = null }
    }
    // The updates indicator by the view switch scrolls down to the Updates section.
    val libScroll = rememberScrollState()
    val updatesY = remember { floatArrayOf(-1f) }
    val toUpdates: () -> Unit = { scope.launch { if (updatesY[0] >= 0f) libScroll.animateScrollTo(updatesY[0].toInt()) } }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        val libLandscape = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        Column(
            Modifier.fillMaxSize().nestedScroll(StickNoRefresh).verticalScroll(libScroll).padding(top = if (libLandscape) 2.dp else 4.dp, bottom = DockClearance),
            // Landscape (16:9 and wider): the games sit close under the tabs, so the view gets the height.
            verticalArrangement = Arrangement.spacedBy(if (libLandscape) 6.dp else 16.dp),
        ) {
            val tabsRow: (@Composable (Modifier) -> Unit)? =
                if (installedAll.isNotEmpty()) { { m ->
                    // The Updates tab is green when chosen, like everything else about updates.
                    RailTabs(
                        labels = libTabs, selected = libTab, onPick = { libTab = it }, modifier = m,
                        indicator = if (libTab == 3) Brush.horizontalGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5A4))) else ButtonBrush,
                    )
                } } else null
            LibraryTitle(
                installedAll.size, withUpdates.size, state.settings.libraryView.takeIf { installedAll.isNotEmpty() }, onLibraryView,
                tabs = if (libLandscape) tabsRow else null, onUpdates = { if (libTabs.size > 3) libTab = 3 else toUpdates() },
                // On the Updates tab the "N updates" pill becomes Update All for them.
                updateAll = if (libTab == 3 && mine.isNotEmpty()) mine else null,
                onAdd = { addingGames = true },
            )
            if (!libLandscape) tabsRow?.invoke(Modifier.padding(horizontal = 16.dp))
            if (mine.isEmpty()) {
                Text(
                    when {
                        installedAll.isEmpty() -> "Installed ports appear here automatically. If one is missing, open its page and tap “Already installed?”. Tap + to add any of your own games."
                        libTab == 1 -> "Tap the star next to Details, or long-press a port in Installed, to add it to your favorites."
                        else -> "Ports you open from here show up in this list."
                    },
                    color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
                )
                // Nothing installed yet: something to start with.
                if (installedAll.isEmpty()) {
                    val picks = remember(catalog, device) { suggestedForDevice(catalog, device, emptySet(), emptySet()) }
                    GameRail("Suggested For Your Device", picks, catalog, state.favorites, onOpenGame, onToggleSaved, onFocusedGame, pins = pins)
                }
            } else run {
                // Recently Played: whenever a different game becomes the newest (just played), the view starts again
                // from the left, on that newest game.
                val newest = if (libTab == 2) mine.firstOrNull()?.id else null
                // (Set straight away, not after composing: the view reads where to start while it's being built.)
                if (newest != null && LibraryFocus.newestSeen != newest) { LibraryFocus.newestSeen = newest; LibraryFocus.last = newest }
                // A new view for each tab, so it starts on the game you were on (when that game is in this tab too).
                androidx.compose.runtime.key(libTab, newest) {
                when (state.settings.libraryView) {
                    games.androidports.app.LibraryView.CoverFlow -> CoverFlow(mine, catalog, installedMap, openGame)
                    games.androidports.app.LibraryView.DepthStream -> DepthStreamView(mine, catalog, installedMap, openGame)
                    games.androidports.app.LibraryView.Blades -> BladesView(mine, catalog, installedMap, openGame)
                    games.androidports.app.LibraryView.ChannelRow -> ChannelRowView(mine, catalog, installedMap, openGame)
                    games.androidports.app.LibraryView.Grid -> LibraryGrid(mine, catalog, installedMap, openGame, state.settings.gridSize.minCellDp.toInt())
                    games.androidports.app.LibraryView.List -> Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        mine.forEach { g -> LibraryRow(g, catalog, installedMap[g.id], SiteCyan, openGame) }
                    }
                }
                }
            }
            // Under the ports: the card about turning on update notifications (until it's on or dismissed). The updates
            // themselves have their own tab.
            if (installedAll.isNotEmpty()) Box(Modifier.onGloballyPositioned { c -> updatesY[0] = (c.positionInParent().y - 16f).coerceAtLeast(0f) }) {
                UpdatesStrip(withUpdates, catalog, onOpenGame, state.settings.installed, showBanner = false)
            }
        }
    }
}

/** Big gradient "Library" heading with the library mark, a count underneath and the view switch on the right. */
@Composable
private fun LibraryTitle(
    count: Int, updates: Int, view: games.androidports.app.LibraryView?, onView: (games.androidports.app.LibraryView) -> Unit,
    /** The Installed / Favorites / Recently Played tabs: in landscape they share the row with the view switch. */
    tabs: (@Composable (Modifier) -> Unit)? = null,
    onUpdates: () -> Unit = {},
    /** The Updates tab is open: Update All for these ports, in place of the "N updates" pill. */
    updateAll: List<games.androidports.core.Game>? = null,
    /** Add Games: pick any of the user's own apps to show on the Play tab. */
    onAdd: (() -> Unit)? = null,
) {
    val coral = Color(0xFFFF6B4A)
    // The view switch, with a small "N updates" badge in front of it when updates are out (tap or A: go to them), and
    // the + for adding your own games.
    val viewSwitch: (@Composable () -> Unit)? = if (view != null || updates > 0 || onAdd != null) { {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onAdd != null) {
                val ap = LocalAp.current
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(ap.tagBg).padFocus(CircleShape).clickable(onClick = onAdd),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Add, contentDescription = "Add Games", tint = ap.text, modifier = Modifier.size(20.dp)) }
            }
            if (updateAll != null) UpdateAllButton(updateAll, small = true)
            else if (updates > 0) {
                val pill = RoundedCornerShape(50)
                Row(
                    Modifier.clip(pill).background(SiteGreen.copy(alpha = 0.18f)).border(1.dp, SiteGreen.copy(alpha = 0.5f), pill)
                        .padFocus(pill).clickable(onClick = onUpdates).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(SiteGreen))
                    Text(if (updates == 1) "1 update" else "$updates updates", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SiteGreen, maxLines = 1)
                }
            }
            if (view != null) LibraryViewSwitch(view, onView)
        }
    } } else null
    // Landscape: no title or counts, just the tabs and the view switch on one row (up in the top bar when the dock is
    // at the bottom).
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    if (config.screenWidthDp > config.screenHeightDp) {
        if (viewSwitch == null && tabs == null) return
        val row: @Composable (Modifier) -> Unit = { m ->
            // Slim until tapped or reached with the controller, like the search row on the Games, Devices and
            // Compatibility pages.
            SlimRow(m) { control ->
                // Tabs on the left; the view switch (and updates badge) pushed to the right edge.
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { tabs?.invoke(control) }
                viewSwitch?.let { v -> Box(control) { v() } }
            }
        }
        if (LocalToolbarInTopBar.current) TopBarContent { row(Modifier.padding(start = 6.dp)) }
        else row(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        return
    }
    PageTitle(
        title = "Play",
        subtitle = buildString {
            append(if (count == 1) "1 port installed" else "$count ports installed")
        },
        colors = listOf(coral, Color(0xFFFF5BB8), Color(0xFFC06BFF)),
        tileColors = listOf(coral, Color(0xFFE0247A), SitePurple),
        icon = { sz -> BooksIcon(sz, tint = androidx.compose.ui.graphics.SolidColor(Color.White)) },
        modifier = Modifier.padding(horizontal = 16.dp),
        trailing = viewSwitch,
    )
}

/** Update All for the Updates tab: asks once, then downloads each port's update (Android asks to install each). */
@Composable
internal fun UpdateAllButton(games: List<games.androidports.core.Game>, small: Boolean = false) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirm by remember { androidx.compose.runtime.mutableStateOf(false) }
    Text(
        "Update All (${games.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (small) 12.sp else 14.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5A4))))
            .padFocus(RoundedCornerShape(50)).clickable { confirm = true }
            .padding(horizontal = if (small) 12.dp else 22.dp, vertical = if (small) 5.dp else 10.dp),
    )
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = LocalAp.current.sheetBg,
        title = { Text("Update all ${games.size} ports?") },
        text = { Text("Each one downloads, then Android asks you to install it.", color = Muted) },
        confirmButton = {
            androidx.compose.material3.TextButton({
                confirm = false
                scope.launch { games.forEach { g -> runCatching { PortUpdates.downloadLatest(context, g) } } }
            }) { Text("Update All") }
        },
        dismissButton = { androidx.compose.material3.TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

/**
 * Updates, kept small: one header row with Update All, then a short row of covers each with its own Update button.
 * Above it, until notifications are allowed (Android 13+), a friendly card explains them before Android asks.
 */
@Composable
private fun UpdatesStrip(games: List<games.androidports.core.Game>, catalog: games.androidports.core.Catalog, onOpenGame: (String) -> Unit, installed: Map<String, String> = emptyMap(), showBanner: Boolean = true) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("port_updates", android.content.Context.MODE_PRIVATE) }
    var allowed by remember { androidx.compose.runtime.mutableStateOf(PortUpdates.notificationsAllowed(context)) }
    var dismissed by remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean("notify_card_dismissed", false)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok -> allowed = ok; if (!ok) { dismissed = true; prefs.edit().putBoolean("notify_card_dismissed", true).apply() } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!allowed && !dismissed) {
            val dismiss = { dismissed = true; prefs.edit().putBoolean("notify_card_dismissed", true).apply() }
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(SiteGreen.copy(alpha = 0.22f), SiteCyan.copy(alpha = 0.14f))))
                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(SiteGreen.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
                    BellIcon(SiteGreen)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Enable update notifications", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("PORTAL checks for port updates twice a day and notifies you when a new update is available.", fontSize = 12.sp, color = Muted)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Turn On", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(SiteGreen, Color(0xFF0E9F6E))))
                                .padFocus(RoundedCornerShape(50)).clickable {
                                    if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                                }.padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            // X, top right: hides this card for good. Tappable, and a stop for the controller too.
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp).clip(RoundedCornerShape(50))
                    .padFocus(RoundedCornerShape(50)).clickable { dismiss() },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Dismiss",
                    tint = Muted, modifier = Modifier.size(18.dp),
                )
            }
            }
        }
        if (games.isEmpty() || !showBanner) return@Column
        // One green banner: overlapping covers, the count and Update All. Tap it to open the list, with each port's
        // installed version → new version and its own Update button.
        var open by remember { androidx.compose.runtime.mutableStateOf(false) }
        val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "updatesChev")
        val bannerShape = RoundedCornerShape(16.dp)
        Column(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(bannerShape)
                .background(
                    if (open) Brush.verticalGradient(listOf(SiteGreen.copy(alpha = 0.18f), SiteCyan.copy(alpha = 0.06f)))
                    else Brush.horizontalGradient(listOf(SiteGreen.copy(alpha = 0.22f), SiteCyan.copy(alpha = 0.12f))),
                )
                .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 500f)),
        ) {
            // The banner's parts are separate stops for the controller: the covers and text (open/close), Update All,
            // and the arrow (open/close).
            var confirmAll by remember { androidx.compose.runtime.mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).padFocus(RoundedCornerShape(12.dp)).clickable { open = !open }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Stacked covers (up to three), hidden while the list is open.
                    if (!open) Box(Modifier.width((30 + 18 * (minOf(games.size, 3) - 1)).dp).height(40.dp)) {
                        games.take(3).forEachIndexed { i, g ->
                            CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.offset(x = (18 * i).dp).zIndex((3 - i).toFloat()).size(width = 30.dp, height = 40.dp)
                                    .clip(RoundedCornerShape(6.dp)).background(Color(0xFF181326))
                                    .border(2.dp, Color(0xFF181326), RoundedCornerShape(6.dp)),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("${games.size} update" + (if (games.size == 1) "" else "s") + " ready", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (!open) {
                            val names = games.take(2).joinToString(", ") { it.name } + if (games.size > 2) " +${games.size - 2}" else ""
                            Text(names, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (games.size > 1) {
                    Text(
                        "Update All", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(SiteGreen, Color(0xFF0E9F6E))))
                            .padFocus(RoundedCornerShape(50)).clickable { confirmAll = true }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                } else UpdateButton(games.first(), small = true, shape = RoundedCornerShape(50))
                Box(
                    Modifier.size(34.dp).clip(CircleShape).padFocus(CircleShape).clickable { open = !open },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = if (open) "Hide updates" else "Show updates",
                        tint = Muted, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            }
            if (confirmAll) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmAll = false },
                    containerColor = LocalAp.current.sheetBg,
                    title = { Text("Update all ${games.size} ports?") },
                    text = { Text("Each one downloads, then Android asks you to install it.", color = Muted) },
                    confirmButton = {
                        androidx.compose.material3.TextButton({
                            confirmAll = false
                            // Downloads run side by side; Android then asks to install each one in turn.
                            scope.launch { games.forEach { g -> runCatching { PortUpdates.downloadLatest(context, g) } } }
                        }) { Text("Update All") }
                    },
                    dismissButton = { androidx.compose.material3.TextButton({ confirmAll = false }) { Text("Cancel") } },
                )
            }
            if (open) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    games.forEach { g ->
                        androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        val current = remember(g.id, installed[g.id]) {
                            installed[g.id]?.let { pkg -> runCatching { context.packageManager.getPackageInfo(pkg, 0).versionName }.getOrNull() }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).clickable { onOpenGame(g.id) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 30.dp, height = 40.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x33000000)),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        androidx.compose.ui.text.buildAnnotatedString {
                                            current?.takeIf { it.isNotBlank() }?.let { append(it); append(" → ") }
                                            pushStyle(androidx.compose.ui.text.SpanStyle(color = SiteGreen, fontWeight = FontWeight.SemiBold))
                                            append(PortUpdates.available[g.id].orEmpty())
                                            pop()
                                        },
                                        fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            UpdateButton(g, small = true, shape = RoundedCornerShape(50))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(g: games.androidports.core.Game, catalog: games.androidports.core.Catalog, onOpenGame: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(CardBg).padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).padFocus(RoundedCornerShape(12.dp)).clickable { onOpenGame(g.id) }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CoverImage(g, catalog.imageUrl(g.cover), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.height(44.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp)).background(Color(0x33000000)),
            )
            Column(Modifier.weight(1f)) {
                Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(PortUpdates.available[g.id].orEmpty(), fontSize = 11.sp, color = SiteGreen, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        UpdateButton(g, small = true, shape = RoundedCornerShape(8.dp))
    }
}

/** A small bell, drawn so it needs no extra icon set. */
@Composable
private fun BellIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val w = size.width; val h = size.height
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.5f, h * 0.1f)
            cubicTo(w * 0.22f, h * 0.1f, w * 0.2f, h * 0.38f, w * 0.2f, h * 0.55f)
            lineTo(w * 0.1f, h * 0.75f); lineTo(w * 0.9f, h * 0.75f); lineTo(w * 0.8f, h * 0.55f)
            cubicTo(w * 0.8f, h * 0.38f, w * 0.78f, h * 0.1f, w * 0.5f, h * 0.1f)
            close()
        }
        drawPath(p, tint)
        drawCircle(tint, radius = w * 0.1f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.86f))
    }
}

private val COMPANY_ORDER = listOf("Nintendo", "Sony", "Microsoft", "Sega", "Other")

/** Which company made a system, for grouping the Systems chips. */
internal fun systemCompany(system: String): String {
    val s = system.lowercase()
    return when {
        // Sega first: "genesis" would otherwise match Nintendo's "nes".
        listOf("sega", "dreamcast", "genesis", "mega drive", "megadrive", "saturn", "game gear", "master system").any { it in s } -> "Sega"
        listOf("nintendo", "switch", "wii", "gamecube", "game cube", "game boy", "gameboy", "gba", "gbc", "nes", "3ds", "n64", "virtual boy").any { it in s } || s == "ds" -> "Nintendo"
        listOf("playstation", "psp", "vita", "ps1", "ps2", "ps3", "ps4", "ps5", "psx").any { it in s } -> "Sony"
        "xbox" in s -> "Microsoft"
        else -> "Other"
    }
}

/** One choice in Your Interests: its name in a tile; picked ones get the gradient outline and a tinted fill. */
@Composable
private fun InterestTile(label: String, on: Boolean, accent: Color?, modifier: Modifier, onClick: () -> Unit) {
    val ap = LocalAp.current
    val shape = RoundedCornerShape(12.dp)
    val tint = accent ?: SitePink
    Column(
        modifier.height(52.dp).clip(shape)
            .background(
                when {
                    !on -> androidx.compose.ui.graphics.SolidColor(ap.tagBg)
                    // Systems fill with their own colour, the same gradient as their tab on the Games page.
                    accent != null -> Brush.horizontalGradient(listOf(accent, androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.3f)))
                    else -> Brush.linearGradient(listOf(tint.copy(alpha = 0.24f), SitePurple.copy(alpha = 0.18f)))
                },
            )
            .border(
                if (on) 1.5.dp else 1.dp,
                when {
                    !on -> androidx.compose.ui.graphics.SolidColor(ap.outline.copy(alpha = 0.5f))
                    accent != null -> androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.35f))
                    else -> ButtonBrush
                },
                shape,
            )
            .padFocus(shape).clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (on && accent != null) Color.White else Color.Unspecified,
        )
    }
}

/**
 * Ports suggested for this device: reported Great/Perfect on a similar chip, RAM or GPU, plus ports that recommend
 * this exact device. Anything in [hidden] or [installed] is left out. Always at least three.
 */
internal fun suggestedForDevice(
    catalog: games.androidports.core.Catalog,
    device: DeviceProfile?,
    hidden: Set<String>,
    installed: Set<String>,
): List<games.androidports.core.Game> {
    val d = device
    val matched = if (d == null) emptyList() else {
        val myGpu = games.androidports.app.gpuKey(d.gpu)
        val similar = catalog.reports.filter { r ->
            r.rating == "Perfect" || r.rating == "Great"
        }.filter { r ->
            val chipMatch = d.toMatch().known && listOf(r).filtered(CompatFilter(matchMyDevice = true), catalog, d.toMatch()).isNotEmpty()
            val gpuMatch = myGpu != null && games.androidports.app.gpuKey(reportHandheld(r, catalog)?.gpu) == myGpu
            chipMatch || gpuMatch
        }.map { it.gameId }
        val recommended = d.handheld?.let { h -> catalog.games.filter { h.id in it.recommendedHandheldIds }.map { it.id } }.orEmpty()
        (recommended + similar).distinct()
            .filter { it !in hidden && it !in installed }
            .mapNotNull(catalog::game).filter { !it.flags.delisted }.take(14)
    }
    // Always at least three: top up with popular ports that run well (Great/Perfect reports first).
    return if (matched.size >= 3) matched else {
        val runsWell = catalog.reports.filter { it.rating == "Perfect" || it.rating == "Great" }.map { it.gameId }.toSet()
        val have = matched.map { it.id }.toSet()
        val fill = catalog.games.asSequence()
            .filter { !it.flags.delisted && it.id !in have && it.id !in hidden && it.id !in installed }
            .sortedWith(compareByDescending<games.androidports.core.Game> { it.id in runsWell }.thenByDescending { it.stats.downloads })
            .take(maxOf(6 - matched.size, 3 - matched.size)).toList()
        matched + fill
    }
}
