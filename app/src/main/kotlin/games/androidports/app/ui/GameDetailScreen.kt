package games.androidports.app.ui

import games.androidports.core.isPremium
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.KeyboardArrowDown
import games.androidports.app.StickNoRefresh

import androidx.compose.ui.input.nestedscroll.nestedScroll

import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import games.androidports.core.readyToPlay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.focusable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.app.DeviceProfile
import games.androidports.app.R
import games.androidports.app.ReleaseFetcher
import games.androidports.app.ReleaseInfo
import games.androidports.app.forGame
import games.androidports.app.latestFor
import games.androidports.app.driverTip
import games.androidports.core.filesRecipe
import games.androidports.core.needsGameFiles
import games.androidports.app.formatBytes
import games.androidports.core.Catalog
import games.androidports.core.Game
import games.androidports.core.GithubRef
import games.androidports.core.Report
import games.androidports.core.platformGroups
import games.androidports.core.prettyLabel
import games.androidports.core.ratingRank

private fun playStoreUrl(g: Game): String? =
    listOfNotNull(g.links.source, g.links.download).firstOrNull { it.contains("play.google.com", ignoreCase = true) }

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GameDetailScreen(
    game: Game,
    catalog: Catalog,
    saved: Boolean,
    installedPackage: String?,
    /** True when [installedPackage] was matched by name and the user hasn't confirmed it yet. */
    guessedInstall: Boolean = false,
    onRejectGuess: (String) -> Unit = {},
    /** The app the user said isn't this port (shown with an Undo), if any. */
    rejectedPackage: String? = null,
    onUndoReject: () -> Unit = {},
    device: DeviceProfile?,
    onToggleSaved: () -> Unit,
    onLinkInstalled: (String?) -> Unit,
    onOpenHandheld: (String) -> Unit,
    onReport: () -> Unit,
    onOpenGame: (String) -> Unit,
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    /** Every installed port (game id → app), for the uninstall prompt's check of shared game files. */
    installedAll: Map<String, String> = emptyMap(),
    /** Opens the Games tab filtered by a tag picked on this page (a fresh filter with just that one change). */
    onFilterGames: ((games.androidports.core.GameFilter) -> games.androidports.core.GameFilter) -> Unit = {},
) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenWidthDp < 600
    var picking by remember { mutableStateOf(false) }
    // The user may have uninstalled it since; only treat it as installed while the app still resolves.
    val installedLabel = installedPackage?.let { context.appLabel(it) }
    val playUrl = playStoreUrl(game)
    // Premium: an official port (the tag). Priced: costs money (the price beside the buttons). Not always the same.
    val premium = game.isPremium
    val paid = !game.pricing.isFree && game.pricing.price > 0.0
    // The compatibility preview tag near the top scrolls the page down to the Compatibility card.
    val pageScroll = rememberScrollState()
    val pageDensity = androidx.compose.ui.platform.LocalDensity.current
    val pageScope = androidx.compose.runtime.rememberCoroutineScope()
    val viewportTop = remember { floatArrayOf(0f) }
    val compatTop = remember { floatArrayOf(-1f) }
    val compatFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val gameReports = remember(game.id, catalog) { catalog.reportsFor(game.id) }
    val reportAverage = remember(gameReports) { averageRating(gameReports) }
    val filesTop = remember { floatArrayOf(-1f) }
    val compareTop = remember { floatArrayOf(-1f) }
    val scrollToCard: (FloatArray, androidx.compose.ui.focus.FocusRequester?, Boolean) -> Unit = { top, focus, moveFocus ->
        pageScope.launch {
            if (top[0] < 0f) kotlinx.coroutines.delay(360) // the lower cards appear just after the page opens
            if (top[0] >= 0f) {
                // top is the card's place in the page's content (scroll offset taken out), so this lands its top just
                // under the top bar.
                val margin = with(pageDensity) { 72.dp.toPx() }
                pageScroll.animateScrollTo((top[0] - viewportTop[0] - margin).toInt().coerceIn(0, pageScroll.maxValue))
            }
            if (moveFocus && focus != null) runCatching { focus.requestFocus() }
        }
    }
    val toCompat: (Boolean) -> Unit = { scrollToCard(compatTop, compatFocus, it) }
    val toFiles: (Boolean) -> Unit = { scrollToCard(filesTop, null, it) }
    val toCompare: (Boolean) -> Unit = { scrollToCard(compareTop, null, it) }
    val bg = MaterialTheme.colorScheme.background

    // Pull down to refresh (the catalog: ratings, reports and versions).
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
    // Extra room at the bottom so the last lines and recommended devices clear the bottom dock.
    Column(
        Modifier.fillMaxSize().nestedScroll(StickNoRefresh)
            .onGloballyPositioned { viewportTop[0] = it.positionInRoot().y }
            .verticalScroll(pageScroll).padding(bottom = DockClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---- Hero. Portrait ("Poster"): a wide screenshot fading into the page, the cover centred over its lower edge
        // like a game case, then the name, developer and chips centred under it, and the three tiles. Landscape: a short
        // banner with the cover on the left and the name, chips and tiles beside it, so it all fits on the first screen.
        val conf = LocalConfiguration.current
        val landscape = conf.screenWidthDp > conf.screenHeightDp
        // Switching between ports of the same game updates this page in place (no second page, nothing overlaps): the
        // pictures cross-fade once the new ones are ready (SmoothImage), the toggle's fill slides over, and nothing dims.
        val fadeIn: Modifier = Modifier
        val heroH = when { landscape -> 120.dp; compact -> 150.dp; else -> 180.dp }
        val coverBox: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { w ->
            Box(
                Modifier.width(w).aspectRatio(3f / 4f)
                    .shadow(16.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                catalog.imageUrl(game.cover).let { u -> if (u == null) CoverPlaceholder(game, Modifier.fillMaxSize()) else SmoothImage(u, Modifier.fillMaxSize()) }
                HeartButton(saved, onToggleSaved, Modifier.align(Alignment.TopEnd).padding(5.dp), size = 32.dp)
            }
        }
        val chips: @Composable (Boolean) -> Unit = { centred ->
            FlowRow(
                Modifier.padding(top = 10.dp),
                horizontalArrangement = if (centred) Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (game.flags.delisted) StatusPill("Delisted", Muted)
                if (premium) StatusPill("Premium", SiteAmber)
                // Tags open the Games tab filtered by them (tap, or A with a controller).
                when {
                    game.port.readyToRun == false -> StatusPill("Requires Game Files", Pink, onClick = { onFilterGames { it.copy(requiresFilesOnly = true) } })
                    game.port.readyToRun == true && !premium -> StatusPill("Ready To Run", Good, onClick = { onFilterGames { it.copy(readyToRunOnly = true) } })
                }
                game.platformGroups().forEach { p -> Tag(prettyLabel(p), onClick = { onFilterGames { it.copy(platforms = setOf(p)) } }) }
                // (Controls, porting method and the Android version are in Port Details further down.)
            }
        }
        Box(Modifier.fillMaxWidth().then(fadeIn)) {
            // Banner art: the Fan Art, else the Screenshot column. Games with neither keep the old pick (a different
            // picture from the page background, which shows the first port screenshot).
            val heroImage = catalog.imageUrl(
                game.fanArt ?: game.screenshot
                    ?: game.screenshots.getOrNull(1) ?: game.cover ?: game.screenshots.firstOrNull(),
            )
            SmoothImage(heroImage, Modifier.fillMaxWidth().height(heroH).background(MaterialTheme.colorScheme.surfaceVariant))
            Box(
                Modifier.fillMaxWidth().height(heroH)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.35f), bg))),
            )
            if (landscape) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 28.dp).padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    coverBox(128.dp)
                    Column(Modifier.weight(1f)) {
                        Text(game.name, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        game.developer?.let { Text("by $it", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        chips(false)
                        Spacer(Modifier.height(12.dp))
                        HeaderStats(game, gameReports.size, reportAverage, onCompat = toCompat, onFiles = toFiles)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = if (compact) 32.dp else 44.dp).padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    coverBox(if (compact) 148.dp else 168.dp)
                    Text(
                        game.name, fontSize = if (compact) 24.sp else 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp),
                    )
                    game.developer?.let { Text("by $it", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    chips(true)
                }
            }
        }

        Column(Modifier.padding(horizontal = if (landscape) 24.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- Stats (portrait; landscape has them beside the cover): community rating, how it runs (tap for the
            // reports), and game files or the Android version.
            if (!landscape) Box(fadeIn) { HeaderStats(game, gameReports.size, reportAverage, onCompat = toCompat, onFiles = toFiles) }

            // ---- Other versions of this port (e.g. two developers' ports of the same game): a toggle to jump between them.
            VersionToggle(game, catalog, onOpenGame, onCompare = { toCompare(false) })

            Column(fadeIn, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- Get it
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (installedLabel != null && installedPackage != null) {
                        // Already on this device: the main button plays it.
                        GradientButton("Play", { if (!context.launchApp(installedPackage)) onLinkInstalled(null) })
                        // A newer release of the installed port: update it right here (between Play and Source). The
                        // page checks for itself too, so it shows without visiting the Library first.
                        val newer = games.androidports.app.PortUpdates.available[game.id] ?: rememberPageUpdate(game, installedPackage)
                        if (newer != null && game.links.github != null) InAppDownloadButton(game, idleLabel = "Update", highlight = true)
                    } else if (playUrl != null) {
                        Image(
                            painter = painterResource(R.drawable.get_it_on_google_play),
                            contentDescription = "Get it on Google Play",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(44.dp).padFocus(RoundedCornerShape(10.dp)).clickable { context.openUrl(playUrl) },
                        )
                    } else {
                        // GitHub ports download inside the app; anything else still opens in the browser, so it says
                        // Download there (the app can't install it for you).
                        if (game.links.github != null) InAppDownloadButton(game)
                        else game.links.download?.let { url -> GradientButton("Download", { context.openUrl(url) }) }
                    }
                    val price: @Composable () -> Unit = {
                        Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) { Text("$" + "%.2f".format(game.pricing.price), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                    val isInstalled = installedLabel != null && installedPackage != null
                    // Not installed: the price next to the button that gets it. Installed: at the end, after Uninstall.
                    if (paid && !isInstalled) price()
                    val sourceButton: @Composable () -> Unit = {
                        game.links.source?.takeIf { it != playUrl }?.let { url -> SourceButton { context.openUrl(url) } }
                    }
                    // Source, then the Get it on Obtainium badge to its right.
                    sourceButton()
                    game.links.obtainium?.let { url ->
                        // No clip or forced ratio: the badge brings its own rounded corners.
                        Image(
                            painter = painterResource(R.drawable.get_it_on_obtainium),
                            contentDescription = "Get it on Obtainium",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(44.dp).padFocus(RoundedCornerShape(10.dp)).clickable { context.openUrl(url, "Obtainium isn't installed.") },
                        )
                    }
                    // Uninstall (installed ports): last in the row, after Source and Obtainium, as a quiet outlined
                    // button. It asks first (with a tick box) before Android's own uninstaller.
                    if (installedLabel != null && installedPackage != null) {
                        var uninstalling by remember(game.id) { mutableStateOf(false) }
                        val unShape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.height(44.dp).clip(unShape).border(1.dp, LocalAp.current.outline, unShape)
                                .padFocus(unShape).clickable { uninstalling = true }.padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("Uninstall", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Muted, maxLines = 1) }
                        if (uninstalling) UninstallDialog(game, installedPackage, catalog, installedAll) { uninstalling = false }
                    }
                    if (paid && isInstalled) price()
                }
                if (rejectedPackage != null && installedPackage == null) {
                    val name = remember(rejectedPackage) { context.appLabel(rejectedPackage) ?: rejectedPackage }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TagBg).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Not linked to $name", fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text("Undo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentSoft,
                            modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable(onClick = onUndoReject).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                if (game.links.download != null || playUrl != null || installedLabel != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (installedLabel != null) {
                            Text("Installed as $installedLabel", fontSize = 13.sp, color = Good)
                            Text("Open", fontSize = 13.sp, color = AccentSoft, textDecoration = TextDecoration.Underline,
                                modifier = Modifier.padFocus(RoundedCornerShape(10.dp)).clickable { if (!context.launchApp(installedPackage!!)) onLinkInstalled(null) })
                            Text("Change", fontSize = 13.sp, color = Muted, textDecoration = TextDecoration.Underline,
                                modifier = Modifier.clickable { picking = true })
                        } else {
                            Text("Already installed?", fontSize = 13.sp, color = AccentSoft, textDecoration = TextDecoration.Underline,
                                modifier = Modifier.clickable { picking = true })
                        }
                    }
                }
                if (game.port.readyToRun == false) {
                    Text("Needs game files from your own copy of the game.", fontSize = 12.sp, color = Muted)
                }
            }

            game.summary?.let { Text(it, fontSize = 15.sp) }

            if (game.screenshots.isNotEmpty()) {
                // Tap a picture (or press A on it) to see it big; swipe or D-pad through them there.
                var viewing by remember(game.id) { mutableStateOf<Int?>(null) }
                viewing?.let { start -> ScreenshotViewer(game.screenshots.map { catalog.imageUrl(it) }, start) { viewing = null } }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(game.screenshots, key = { _, shot -> shot }) { idx, s ->
                        AsyncImage(
                            model = catalog.imageUrl(s),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            // Focusable so a controller can land on the pictures and move through them (the row follows).
                            modifier = Modifier.height(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                                .padFocus(RoundedCornerShape(10.dp)).clickable { viewing = idx },
                        )
                    }
                }
            }

            // ---- Dual screen, AI, alpha/beta, game modes.
            PortDetailsCard(game, onFilterGames)

            // ---- What the port needs, checked against this device, then the driver for this GPU, then (once the
            // port is installed) the game files wizard.
            val filesHere = game.needsGameFiles()
            val markFiles = Modifier.onGloballyPositioned { filesTop[0] = it.positionInRoot().y + pageScroll.value.toFloat() }
            Box(if (filesHere) Modifier else markFiles) { RequirementsCard(game, device) }
            val mentionsDriver = listOfNotNull(game.installSummary, game.notes).any { it.contains("driver", true) || it.contains("turnip", true) } ||
                game.port.methods.any { it.contains("wrapper", true) || it.contains("emulat", true) }
            val tip = remember(device, games.androidports.app.TurnipDrivers.picks) { device?.driverTip() }
            if (mentionsDriver && tip != null) DriverCard(tip.headline, tip.body, tip.linkLabel, tip.url, tip.altLabel, tip.altUrl)
            // Shown before installing too, so you know whether you have the game files first.
            if (filesHere) Box(markFiles) { GameFilesCard(game, installedPackage?.takeIf { installedLabel != null }) }

            game.installSummary?.let {
                InfoCard("How To Install") { MarkdownText(it) }
            }

            Deferred {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- Releases from GitHub
            game.links.github?.let { ReleasesCard(it, game, installedPackage?.takeIf { installedLabel != null }) }

            // ---- Compatibility
            Box(Modifier.onGloballyPositioned { compatTop[0] = it.positionInRoot().y + pageScroll.value.toFloat() }) {
                CompatibilityCard(game, catalog, onReport, compatFocus, device)
            }

            // ---- Other ports of the same game
            Box(Modifier.onGloballyPositioned { compareTop[0] = it.positionInRoot().y + pageScroll.value.toFloat() }) {
                CompareCard(game, catalog, onOpenGame)
            }

            val handhelds = game.recommendedHandheldIds.mapNotNull(catalog::handheld)
            if (handhelds.isNotEmpty()) {
                SectionTitle("Recommended Devices")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(handhelds, key = { it.id }) { h ->
                        HandheldCard(h, catalog.imageUrl(h.hero ?: h.images.firstOrNull()), { onOpenHandheld(h.id) }, Modifier.width(170.dp))
                    }
                }
            }

            game.notes?.let { InfoCard("Notes") { MarkdownText(it) } }
            }
            }
            }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
    }

    if (picking) {
        InstalledAppPicker(
            gameName = game.name,
            current = installedPackage,
            onPick = { pkg ->
                // "Not Installed": unlinking alone wasn't enough when the app had been found automatically (it was
                // just found again). So that app is also marked as not this port; the page offers Undo for it.
                if (pkg == null) installedPackage?.let(onRejectGuess)
                onLinkInstalled(pkg)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft)
        content()
    }
}

@Composable
fun DriverCard(headline: String, body: String, linkLabel: String?, url: String?, altLabel: String? = null, altUrl: String? = null) {
    val context = LocalContext.current
    // Folded to one line or open; the choice is remembered and used on every game page.
    val prefs = remember { context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE) }
    var folded by remember { mutableStateOf(prefs.getBoolean("driver_compact", false)) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (folded) 0f else 180f, label = "driverChevron")
    // Explicit controller routes between the header and the download buttons: the buttons are small and sit at the
    // left, so the D-pad / stick's own search could jump past them to the next card.
    val headFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val linkFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val altFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val hasLink = !folded && linkLabel != null && url != null
    val hasAlt = !folded && altLabel != null && altUrl != null
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(SiteGreen.copy(alpha = 0.18f), SiteBlue.copy(alpha = 0.14f))))
            .animateContentSize()
            .padding(horizontal = 14.dp, vertical = if (folded) 8.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .focusRequester(headFocus)
                .focusProperties { if (hasLink) down = linkFocus else if (hasAlt) down = altFocus }
                .padFocus(RoundedCornerShape(10.dp)).clickable {
                folded = !folded
                prefs.edit().putBoolean("driver_compact", folded).apply()
            }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(headline, fontWeight = FontWeight.ExtraBold, fontSize = if (folded) 14.sp else 15.sp, modifier = Modifier.weight(1f), maxLines = if (folded) 1 else 2, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = if (folded) "Show driver details" else "Make this smaller",
                tint = Muted, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn },
            )
        }
        if (!folded) {
            Text(body, fontSize = 13.sp, color = Muted)
            if (linkLabel != null && url != null) {
                Text(
                    "$linkLabel ↗",
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(SiteGreen.copy(alpha = 0.22f))
                        .focusRequester(linkFocus)
                        .focusProperties { up = headFocus; if (hasAlt) down = altFocus }
                        .padFocus(RoundedCornerShape(50)).clickable { context.openUrl(url) }.padding(horizontal = 14.dp, vertical = 7.dp),
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SiteGreen,
                )
            }
            // The second choice, quieter than the first.
            if (altLabel != null && altUrl != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ALTERNATE DRIVER", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
                    Text(
                        "$altLabel ↗",
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, SiteGreen.copy(alpha = 0.4f), RoundedCornerShape(50))
                            .focusRequester(altFocus)
                            .focusProperties { up = if (hasLink) linkFocus else headFocus }
                            .padFocus(RoundedCornerShape(50)).clickable { context.openUrl(altUrl) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = SiteGreen,
                    )
                }
            }
        }
    }
}

/**
 * A picture that fades in once it has loaded (instead of cutting in all at once, which shows on slower devices), and
 * keeps showing the previous one underneath until the new one has fully faded in, so swapping the model (e.g.
 * switching to another port of the same game) never flashes an empty box.
 */
@Composable
private fun SmoothImage(model: Any?, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    var shown by remember { mutableStateOf<Any?>(null) }
    Box(modifier) {
        if (shown != null && shown != model) {
            AsyncImage(model = shown, contentDescription = null, contentScale = contentScale, modifier = Modifier.matchParentSize())
        }
        androidx.compose.runtime.key(model) {
            val fade = remember { androidx.compose.animation.core.Animatable(0f) }
            var loaded by remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(loaded) {
                if (!loaded) return@LaunchedEffect
                fade.animateTo(1f, androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                shown = model
            }
            AsyncImage(
                model = model, contentDescription = null, contentScale = contentScale,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = fade.value },
                onSuccess = { loaded = true },
            )
        }
    }
}

// ------------------------------------------------------------------ Releases

/**
 * The newer release tag for an installed port, worked out on its own page (GitHub answers are cached for a few
 * minutes), so the Update button shows without a trip to the Library. Null while checking or when up to date.
 */
@Composable
private fun rememberPageUpdate(game: Game, installedPackage: String?): String? {
    val context = LocalContext.current
    val ref = game.links.github
    val tag by produceState<String?>(null, game.id, installedPackage) {
        if (ref == null || installedPackage == null) { value = null; return@produceState }
        val info = runCatching { context.packageManager.getPackageInfo(installedPackage, 0) }.getOrNull() ?: return@produceState
        val rel = runCatching { ReleaseFetcher.load(ref) }.getOrNull()?.latestFor(game) ?: return@produceState
        val sameAsApp = games.androidports.app.ApkInstaller.installedVersion(context, game.id) == rel.tag
        value = if (!sameAsApp && games.androidports.app.PortUpdates.isNewer(rel.tag, rel.published, info.versionName, info.lastUpdateTime)) rel.tag else null
    }
    return tag
}

/**
 * Port details at a glance: dual screen support, generative AI, how finished it is (alpha / beta / pre-release) and the
 * ways to play (online, co-op, local wireless...). Rows without an answer are left out; the card hides when all are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortDetailsCard(game: Game, onFilterGames: ((games.androidports.core.GameFilter) -> games.androidports.core.GameFilter) -> Unit) {
    val dual = game.port.dualScreen?.takeIf { it.isNotBlank() }
    val aiBadge = game.badges.firstOrNull { it.equals("AI Used", true) } ?: game.badges.firstOrNull { it.equals("No Gen AI", true) }
    val ai = when {
        aiBadge == null -> null
        aiBadge.equals("AI Used", true) -> "AI used"
        else -> "No generative AI"
    }
    val stage = (game.badges.filter { it in setOf("Alpha", "Beta", "Experimental", "Archived") } +
        listOfNotNull("Pre-release".takeIf { game.flags.preRelease })).distinct()
    val modes = game.playModes.ifEmpty { game.modes }
    val extras = game.badges.filter { it in setOf("Online Only", "Subscription Required") }
    // Moved here from the tags under the title: how it's played, how it was ported, and the Android version it needs.
    val controls = game.port.controllerSupport.filter { it.isNotBlank() }
    val methods = game.port.methods.filter { it.isNotBlank() }
    val minAndroid = game.port.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }
    if (dual == null && ai == null && stage.isEmpty() && modes.isEmpty() && extras.isEmpty() && controls.isEmpty() && methods.isEmpty() && minAndroid == null) return
    InfoCard("Port Details") {
        @Composable
        fun Line(
            label: String, values: List<String>, icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
            good: (String) -> Boolean = { false }, filter: ((String) -> ((games.androidports.core.GameFilter) -> games.androidports.core.GameFilter)?)? = null,
        ) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.width(118.dp).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    icon?.let { Icon(it, contentDescription = null, tint = Muted, modifier = Modifier.size(14.dp)) }
                    Text(label, fontSize = 13.sp, color = Muted)
                }
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    values.forEach { v ->
                        val c = if (good(v)) Good else ThemeText
                        val change = filter?.invoke(v)
                        val shape = RoundedCornerShape(50)
                        Text(
                            v, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c,
                            modifier = Modifier.clip(shape).background(if (good(v)) Good.copy(alpha = 0.14f) else TagBg)
                                // Every chip can take the controller selector (so the page can be read chip by chip); the
                                // ones with a matching Games filter open it.
                                .padFocus(shape)
                                .then(if (change != null) Modifier.clickable { onFilterGames(change) } else Modifier.focusable())
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        // Each value opens the Games tab filtered by it, where the catalog has a matching filter.
        dual?.let { d ->
            Line("Dual Screen", listOf(if (d == "Yes (Requires Mod)") "Yes, with a mod" else d), null, { v -> v.startsWith("Yes") }) { { f: games.androidports.core.GameFilter -> f.copy(dualScreen = setOf(d)) } }
        }
        ai?.let { Line("Generative AI", listOf(it), good = { v -> v == "No generative AI" }) { { f: games.androidports.core.GameFilter -> f.copy(tags = setOf(aiBadge!!)) } } }
        if (controls.isNotEmpty()) Line("Controls", controls) { v -> { f: games.androidports.core.GameFilter -> f.copy(controllers = setOf(v)) } }
        if (methods.isNotEmpty()) Line("Porting method", methods) { v -> { f: games.androidports.core.GameFilter -> f.copy(methods = setOf(v)) } }
        minAndroid?.let { Line("Minimum Android", listOf("Android $it+")) }
        if (stage.isNotEmpty()) Line("Stage", stage) { v -> if (v == "Pre-release") null else ({ f: games.androidports.core.GameFilter -> f.copy(tags = setOf(v)) }) }
        if (modes.isNotEmpty()) Line("Game modes", modes)
        if (extras.isNotEmpty()) Line("Good to know", extras) { v -> { f: games.androidports.core.GameFilter -> f.copy(tags = setOf(v)) } }
    }
}

@Composable
private fun ReleasesCard(ref: GithubRef, game: Game, installedPackage: String? = null) {
    val context = LocalContext.current
    // The installed app's version name (null when the port isn't installed).
    val installedInfo = remember(installedPackage) {
        installedPackage?.let { runCatching { context.packageManager.getPackageInfo(it, 0) }.getOrNull() }
    }
    val installedName = installedPackage?.let { installedInfo?.versionName ?: "" }
    val installedAt = installedInfo?.lastUpdateTime ?: 0L
    var attempt by remember(ref) { mutableStateOf(0) }
    // Already fetched (e.g. switching to the other port, which loads its releases ahead): shown at once, no spinner.
    val result by produceState<Result<List<ReleaseInfo>>?>(ReleaseFetcher.cached(ref)?.let { Result.success(it) }, ref, attempt) {
        val ready = if (attempt == 0) ReleaseFetcher.cached(ref) else null
        if (ready != null) value = Result.success(ready)
        else { value = null; value = runCatching { ReleaseFetcher.load(ref) } }
    }
    val r = result
    // Nothing to show when the repo has no releases this port can install.
    if (r != null && r.isSuccess && r.getOrNull().orEmpty().forGame(game).isEmpty()) return

    InfoCard("Latest Releases") {
        when {
            r == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Checking GitHub…", color = Muted, fontSize = 13.sp)
            }
            r.isFailure -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.exceptionOrNull()?.message ?: "Couldn't load releases.", color = Muted, fontSize = 13.sp)
                Pill("Try Again", false, { attempt++ }, compact = true)
            }
            else -> {
                val list = r.getOrNull().orEmpty().forGame(game).take(8)
                val latestStable = list.firstOrNull { !it.prerelease }
                val latestPre = list.firstOrNull { it.prerelease }
                // The latest release (and the latest pre-release) stay in view; older ones fold into a dropdown, closed
                // until it's tapped (or picked with the controller).
                val latest = list.filter { it === latestStable || it === latestPre }
                val older = list.filterNot { it === latestStable || it === latestPre }
                // Which release is on this device: the one installed through the app (if the app still matches it), else
                // the release whose version number matches the app's, else the latest one when no update is waiting.
                val installedTag = remember(list, installedName) {
                    if (installedName == null) null
                    else {
                        val ups = games.androidports.app.PortUpdates
                        val viaApp = games.androidports.app.ApkInstaller.installedVersion(context, game.id)
                            ?.let { t -> list.firstOrNull { it.tag == t } }
                            ?.takeIf { ups.sameVersion(it.tag, installedName) != false }
                        (viaApp ?: list.firstOrNull { ups.sameVersion(it.tag, installedName) == true }
                            ?: latestStable?.takeIf { ups.available[game.id] == null && list.none { r -> ups.sameVersion(r.tag, installedName) != null } })
                            ?.tag
                    }
                }
                var showOlder by remember(ref) { mutableStateOf(installedTag != null && older.any { it.tag == installedTag }) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    latest.forEach { rel -> ReleaseRow(rel, game.id, isLatest = true, installed = rel.tag == installedTag, newer = installedName != null && rel.tag != installedTag && games.androidports.app.PortUpdates.isNewer(rel.tag, rel.published, installedName, installedAt)) { apk -> startDownload(context, game, apk, rel.tag) } }
                    if (older.isNotEmpty()) {
                        // A tinted bar in the accent colour (not grey), so it reads clearly on the card.
                        val accent = AccentSoft
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0.07f))))
                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padFocus(RoundedCornerShape(12.dp)).clickable { showOlder = !showOlder }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Previous Releases", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ThemeText, modifier = Modifier.weight(1f))
                            Text(
                                "${older.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(ThemeText.copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 1.dp),
                            )
                            Icon(if (showOlder) ApIcons.ArrowUp else ApIcons.ArrowDown, null, tint = accent, modifier = Modifier.size(18.dp))
                        }
                        AnimatedVisibility(showOlder) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                older.forEach { rel -> ReleaseRow(rel, game.id, isLatest = false, installed = rel.tag == installedTag, newer = installedName != null && rel.tag != installedTag && games.androidports.app.PortUpdates.isNewer(rel.tag, rel.published, installedName, installedAt)) { apk -> startDownload(context, game, apk, rel.tag) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseRow(rel: ReleaseInfo, gameId: String, isLatest: Boolean, installed: Boolean = false, newer: Boolean = false, open: (games.androidports.app.ApkAsset) -> Unit) {
    var all by remember(rel.tag) { mutableStateOf(false) }
    val dlStates by games.androidports.app.ApkInstaller.states.collectAsState()
    val label = when {
        !rel.prerelease -> if (isLatest) "Latest" else null
        rel.title.contains("alpha", true) || rel.tag.contains("alpha", true) -> "Alpha"
        rel.title.contains("beta", true) || rel.tag.contains("beta", true) -> "Beta"
        else -> "Pre-release"
    }
    val labelColor = if (rel.prerelease) SiteAmber else SiteGreen
    // The newest pre-release also wears "Latest", next to its Pre-release / Alpha / Beta tag.
    val latestToo = rel.prerelease && isLatest
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TagBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Tag and label on the left, the date always at the right edge (above the Download buttons).
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rel.tag, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (latestToo) {
                    Text(
                        "Latest", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SiteGreen,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(SiteGreen.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                label?.let {
                    Text(
                        it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = labelColor,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(labelColor.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            if (rel.published.isNotBlank()) Text(rel.published, fontSize = 11.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
        val shown = if (all) rel.apks else rel.apks.take(3)
        shown.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).padFocus(RoundedCornerShape(8.dp)).clickable { open(a) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(formatBytes(a.bytes), if (a.zipped) "Zip · the app unzips it" else null, if (a.downloads > 0) "${a.downloads} downloads" else null).joinToString(" · "), fontSize = 11.sp, color = Muted)
                }
                // Shows this file's download as it happens (percent, then Install), instead of a plain Download.
                val st = dlStates[gameId]?.takeIf {
                    (it as? games.androidports.app.DownloadState.Running)?.fileName == a.name || (it as? games.androidports.app.DownloadState.Ready)?.fileName == a.name ||
                        (it as? games.androidports.app.DownloadState.Paused)?.fileName == a.name
                }
                val label = when (st) {
                    is games.androidports.app.DownloadState.Running -> st.progress?.let { "${(it * 100).toInt()}%" } ?: "Downloading…"
                    is games.androidports.app.DownloadState.Paused -> "Paused"
                    else -> when { installed -> "Installed"; newer -> "Update"; else -> "Install" }
                }
                // The release that's on this device: a soft blue "Installed" (still tappable to reinstall); a newer
                // one than what's installed: a green "Update", like the Update button.
                val grey = installed && st == null
                val green = newer && !installed
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Brush.linearGradient(listOf(Color(0x33808080), Color(0x33808080)))),
                    contentAlignment = Alignment.Center,
                ) {
                    val p = (st as? games.androidports.app.DownloadState.Running)?.progress ?: if (st is games.androidports.app.DownloadState.Running) 0.1f else 1f
                    if (!grey) Box(Modifier.matchParentSize()) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(if (green) Brush.linearGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5A4))) else ButtonBrush))
                    }
                    else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(0xCC3B6FD8), Color(0xCC5AA2F0)))))
                    Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
        if (rel.apks.size > 3) {
            Text(if (all) "Show fewer" else "Show all ${rel.apks.size} files", fontSize = 12.sp, color = AccentSoft, modifier = Modifier.padFocus(RoundedCornerShape(10.dp)).clickable { all = !all })
        }
    }
}

// ------------------------------------------------------------------ Compatibility

@Composable
private fun CompatibilityCard(game: Game, catalog: Catalog, onReport: () -> Unit, focus: androidx.compose.ui.focus.FocusRequester? = null, device: DeviceProfile? = null) {
    val reports = remember(game.id, catalog) {
        catalog.reportsFor(game.id).sortedWith(compareByDescending<Report> { ratingRank(it.rating) }.thenBy { it.deviceName ?: "" })
    }
    // Opened from a report on the Compatibility page: that report shows (even past the first five), notes open.
    val target = remember(game.id) { PageHints.openReport?.takeIf { id -> reports.any { it.id == id } } }
    androidx.compose.runtime.LaunchedEffect(game.id) { PageHints.openReport = null }
    var all by remember(game.id) { mutableStateOf(target != null && reports.indexOfFirst { it.id == target } >= 5) }
    InfoCard("Compatibility") {
        if (reports.isEmpty()) {
            Text("No compatibility reports yet.", color = Muted, fontSize = 14.sp)
        } else {
            // Worked out from the reports themselves (all six ratings), rounded to the nearest rating.
            val average = remember(reports) { averageRating(reports) }
            // Focusable so the preview tag at the top can hand the highlight here.
            Row(
                Modifier.then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                    .padFocus(RoundedCornerShape(10.dp)).focusable().padding(2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                average?.let { RatingChip(it, solid = true) }
                Text((if (reports.size == 1) "" else "on average · ") + "${reports.size} report" + if (reports.size == 1) "" else "s", fontSize = 13.sp, color = Muted)
            }
            val shown = if (all) reports else reports.take(5)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { GameReportRow(it, catalog, device, target = it.id == target) }
            }
            if (reports.size > 5) {
                Pill(if (all) "Show Fewer" else "Show All ${reports.size}", false, { all = !all }, compact = true)
            }
        }
        // A prettier call to action than a plain outlined button.
        Row(
            Modifier.fillMaxWidth().height(50.dp)
                .then(if (reports.isEmpty() && focus != null) Modifier.focusRequester(focus) else Modifier)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(listOf(SiteAmber, SitePink)))
                .padFocus(RoundedCornerShape(14.dp)).clickable(onClick = onReport),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            ReportIcon(22.dp, Color.White)
            Text("Add Compatibility Report", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** A chip for how a port is played (Full Controller Support, Touch Only, Mouse & Keyboard…), with a small icon. */
@Composable
private fun ControlsTag(value: String, onClick: (() -> Unit)? = null) {
    val n = value.lowercase()
    val icon = when {
        "controller" in n || "gamepad" in n -> ApIcons.Controller
        "touch" in n -> ApIcons.Smartphone
        else -> null
    }
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.clip(shape).background(TagBg)
            .then(if (onClick != null) Modifier.padFocus(shape).clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = Muted, modifier = Modifier.size(13.dp)) }
        Text(value, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------ Header stats

/** The three tiles under the header: community rating, how it runs, and game files (or the Android version). */
@Composable
private fun HeaderStats(game: Game, reports: Int, average: String?, onCompat: (Boolean) -> Unit, onFiles: (Boolean) -> Unit) {
    val filesTile = game.port.readyToRun == false
    val minAndroid = game.port.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        // Community rating; tap (or A) to rate the port yourself in a popup.
        val count = game.stats.reviewCount.toInt()
        val stars = game.stats.communityRating?.takeIf { count > 0 && it > 0 }
        val myRating = rememberMyRating(game)
        var rateOpen by remember(game.id) { mutableStateOf(false) }
        if (rateOpen) RatingDialog(game, myRating) { rateOpen = false }
        StatTile(tile, onClick = if (game.flags.delisted) null else ({ _: Boolean -> rateOpen = true })) {
            if (stars != null) Stars(stars, 13.dp, StarGold) else TileBig("No ratings", Muted)
            val mine = myRating.mine
            TileSub(
                when {
                    stars != null && mine != null -> "%.1f · you %s ›".format(stars, if (mine % 1.0 == 0.0) mine.toInt().toString() else mine.toString())
                    stars != null -> "%.1f community ›".format(stars)
                    mine != null -> "You rated it ›"
                    else -> "Tap to rate ›"
                },
            )
        }
        // How it runs: the reports' average, tap (or A) for the Compatibility card.
        StatTile(tile, onClick = onCompat) {
            TileBig(average ?: "No reports", average?.let { ratingColor(it) } ?: Muted)
            TileSub(if (reports == 0) "Compatibility ›" else "$reports report" + (if (reports == 1) "" else "s") + " ›")
        }
        when {
            filesTile -> GameFilesTile(game, tile, onFiles)
            minAndroid != null -> StatTile(tile) {
                TileBig("$minAndroid+")
                TileSub("Android")
            }
        }
    }
}

/**
 * Game files: a gradient stripe on the edge until the files are found in the player's folder, then a green stripe and
 * "Ready". Tap (or A) goes to the game files part of the page.
 */
@Composable
private fun GameFilesTile(game: Game, modifier: Modifier, onClick: (Boolean) -> Unit) {
    val ready = rememberFilesReady(game)
    // The system the game files come from (Softr "Game Files System"), else the port's platform.
    val console = (game.port.gameFilesSystem.firstOrNull { it.isNotBlank() } ?: game.platformGroups().firstOrNull()?.let(::prettyLabel))?.let(::shortConsole)
    val stripe = if (ready) SolidColor(SiteGreen) else Brush.verticalGradient(listOf(Color(0xFFFF5BB8), Color(0xFF9C2FE1)))
    StatTile(modifier, stripe = stripe, onClick = onClick) {
        TileBig(console ?: "Game Files")
        if (ready) TileSub("✓ Ready ›", SiteGreen) else TileSub(if (console != null) "Game files ›" else "Required ›")
    }
}

/** "Nintendo GameCube" → "GameCube", so the console fits on one line in a tile. */
private fun shortConsole(name: String): String =
    listOf("Nintendo ", "Sony ", "Microsoft ", "Sega ").fold(name) { n, brand -> if (n.length > brand.length + 2) n.removePrefix(brand) else n }

/** Whether the player's game files folder has everything this port needs (false until checked, or with no recipe). */
@Composable
private fun rememberFilesReady(game: Game): Boolean {
    val context = LocalContext.current
    val recipe = remember(game) { game.takeIf { it.needsGameFiles() }?.filesRecipe() }
    var ready by remember(game.id) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { games.androidports.app.GameFiles.load(context) }
    val index = games.androidports.app.GameFiles.index
    androidx.compose.runtime.LaunchedEffect(index, recipe) {
        ready = recipe != null && index.isNotEmpty() && games.androidports.app.GameFiles.treeUri(context) != null &&
            runCatching { games.androidports.app.GameFiles.check(context, recipe, game.name).readyToPlay() }.getOrDefault(false)
    }
    return ready
}

@Composable
private fun StatTile(modifier: Modifier, stripe: Brush? = null, onClick: ((Boolean) -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.clip(shape).background(CardBg).border(1.dp, ThemeText.copy(alpha = 0.07f), shape)
            .then(if (onClick != null) Modifier.onFocusChanged { focused = it.isFocused }.padFocus(shape).clickable { onClick(focused) } else Modifier),
    ) {
        if (stripe != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(4.dp).background(stripe))
        Column(
            Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            content = content,
        )
    }
}

@Composable
private fun TileBig(text: String, color: Color = ThemeText) =
    Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun TileSub(text: String, color: Color = Muted) =
    Text(text, color = color, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

/**
 * Other versions of this port, as a card near the top: "2 VERSIONS" and a segmented toggle by developer, the open one
 * selected. Premium (paid, official) versions wear the orange-pink premium gradient instead of the usual pink-purple.
 * Tapping another version opens it with a simple fade. Not shown when there's only one port.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionToggle(game: Game, catalog: Catalog, onOpenGame: (String) -> Unit, onCompare: () -> Unit = {}) {
    // Alphabetical, so the order stays put while switching between them.
    val versions = remember(game.id, catalog) { portVersions(game, catalog).sortedBy { (it.developer ?: it.name).lowercase() } }
    if (versions.size < 2) return
    val names = remember(versions) { versionNames(versions) }
    val pill = RoundedCornerShape(50)
    val premiumBrush = Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFF2E9F)))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(SitePink.copy(alpha = 0.16f), SitePurple.copy(alpha = 0.14f))))
            .border(1.dp, SitePink.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${versions.size}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(pill).background(ButtonBrush).padding(horizontal = 8.dp, vertical = 1.dp),
            )
            Text("PORTS OF THIS GAME", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft, modifier = Modifier.weight(1f))
            // Jumps down to Compare Ports.
            Row(
                Modifier.clip(pill).border(1.dp, AccentSoft.copy(alpha = 0.45f), pill).padFocus(pill).clickable(onClick = onCompare)
                    .padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("Compare", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSoft)
                Icon(ApIcons.ArrowDown, null, tint = AccentSoft, modifier = Modifier.size(14.dp))
            }
        }
        // The fill is drawn behind the names and slides to the one picked. Switching opens the other port's page in
        // place, so the new page starts its fill where the old one was and slides it over.
        val selIndex = versions.indexOfFirst { it.id == game.id }
        // Load the other ports' releases and pictures ahead, so switching to one shows them straight away.
        val prefetchCtx = LocalContext.current
        LaunchedEffect(versions) {
            versions.filter { it.id != game.id }.forEach { g ->
                listOfNotNull(g.cover, g.fanArt ?: g.screenshot ?: g.screenshots.getOrNull(1) ?: g.screenshots.firstOrNull()).mapNotNull(catalog::imageUrl).forEach { u ->
                    coil.Coil.imageLoader(prefetchCtx).enqueue(
                        coil.request.ImageRequest.Builder(prefetchCtx).data(u).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build(),
                    )
                }
                g.links.github?.let { ref -> runCatching { ReleaseFetcher.load(ref) } }
            }
        }
        val cameFrom = remember(game.id) {
            PageHints.versionSwitch?.takeIf { it.second == game.id }?.let { vs -> versions.indexOfFirst { it.id == vs.first } }?.takeIf { it >= 0 }
        }
        val refocus = remember(game.id) { cameFrom != null && PageHints.versionSwitchFocus }
        val bounds = remember(versions) { mutableStateMapOf<Int, androidx.compose.ui.geometry.Rect>() }
        val fill = remember(game.id) {
            androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Rect.Zero, androidx.compose.ui.geometry.Rect.VectorConverter)
        }
        var placed by remember(game.id) { mutableStateOf(false) }
        val start = bounds[cameFrom ?: selIndex]
        val target = bounds[selIndex]
        LaunchedEffect(game.id, start != null && target != null) {
            if (start == null || target == null) return@LaunchedEffect
            fill.snapTo(start)
            placed = true
            if (start != target) fill.animateTo(target, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f))
            PageHints.versionSwitch = null
        }
        // Keeps the fill on the picked name if the row is laid out again (e.g. turning the screen).
        LaunchedEffect(target) { if (placed && target != null && !fill.isRunning) fill.snapTo(target) }
        val selPremium = versions[selIndex.coerceAtLeast(0)].isPremium
        val fillBrush = if (selPremium) premiumBrush else ButtonBrush
        val selFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val padPx = with(androidx.compose.ui.platform.LocalDensity.current) { 3.dp.toPx() }
        // Picked with the controller: the highlight stays on the toggle on the new page.
        LaunchedEffect(game.id, refocus) { if (refocus) { kotlinx.coroutines.delay(80); runCatching { selFocus.requestFocus() } } }

        FlowRow(
            Modifier.clip(RoundedCornerShape(20.dp)).background(TagBg)
                .drawBehind {
                    if (placed) {
                        val r = fill.value
                        drawRoundRect(
                            fillBrush, topLeft = androidx.compose.ui.geometry.Offset(r.left, r.top), size = r.size,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r.height / 2f),
                        )
                    }
                }
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            versions.forEachIndexed { i, g ->
                val sel = g.id == game.id
                val premium = g.isPremium
                var focused by remember { mutableStateOf(false) }
                val textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 14.sp, fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Bold,
                ).let { st ->
                    when {
                        sel -> st.copy(color = Color.White)
                        premium -> st.copy(brush = premiumBrush)
                        else -> st.copy(color = Muted)
                    }
                }
                Text(
                    (if (premium) "★ " else "") + names[i], style = textStyle, maxLines = 1,
                    modifier = Modifier
                        // Where this name sits in the row (the padding of 3dp included), for the sliding fill.
                        .onPlaced { c ->
                            val p = c.positionInParent()
                            bounds[i] = androidx.compose.ui.geometry.Rect(p.x + padPx, p.y + padPx, p.x + padPx + c.size.width, p.y + padPx + c.size.height)
                        }
                        .then(if (sel) Modifier.focusRequester(selFocus) else Modifier)
                        .clip(pill)
                        // Until the fill has measured itself, the picked name wears it directly (no flash of empty).
                        .then(if (sel && !placed) Modifier.background(fillBrush) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .padFocus(pill).clickable {
                            if (!sel) {
                                PageHints.versionSwitch = game.id to g.id
                                PageHints.versionSwitchFocus = focused
                                onOpenGame(g.id)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** The reports' ratings averaged and rounded to the nearest rating (null when none are rated). */
private fun averageRating(reports: List<Report>): String? {
    val ranks = reports.map { ratingRank(it.rating) }.filter { it >= 0 }
    return if (ranks.isEmpty()) null else RATINGS[Math.round(ranks.average()).toInt().coerceIn(0, RATINGS.lastIndex)]
}

/** One report as a device row: device picture, specs, how it ran, and the reporter's notes in a dropdown. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GameReportRow(r: Report, catalog: Catalog, device: DeviceProfile? = null, target: Boolean = false) {
    val handheld = remember(r, catalog) { reportHandheld(r, catalog) }
    val kind = remember(r, catalog) { deviceKind(r, catalog) }
    val notes = r.notes?.takeIf { it.isNotBlank() }
    var open by remember(r.id) { mutableStateOf(target && notes != null) }
    // The report tapped on the Compatibility page: once the page has opened, scroll it into view (notes included).
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val notesFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val rowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val padHere = LocalGamepadConnected.current
    if (target) androidx.compose.runtime.LaunchedEffect(r.id) {
        kotlinx.coroutines.delay(520)
        runCatching { bring.bringIntoView() }
        if (padHere && notes != null) runCatching { notesFocus.requestFocus() }
    }
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(bring).clip(RoundedCornerShape(12.dp)).background(TagBg)
            .then(if (target) Modifier.border(1.5.dp, AccentSoft.copy(alpha = 0.55f), RoundedCornerShape(12.dp)) else Modifier)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The device line is a stop for the selector of its own, and its Notes button right under it is the next one,
        // so up and down go through every report and every Notes button in turn (none get skipped either way).
        Row(
            Modifier.fillMaxWidth().focusRequester(rowFocus)
                .then(if (notes != null) Modifier.focusProperties { down = notesFocus } else Modifier)
                .clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp))
                .clickable { if (notes != null) open = !open },
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(72.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)).deviceBackdrop(), contentAlignment = Alignment.Center) {
                val img = catalog.imageUrl(handheld?.hero ?: handheld?.images?.firstOrNull())
                if (img != null) AsyncImage(img, contentDescription = r.deviceName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                else Icon(kind.icon(), contentDescription = null, tint = Muted, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DeviceLine(r, catalog, 13, remember(r, device) { deviceAffinity(r, catalog, device) })
            }
            RatingChip(r.rating, solid = true)
        }
        if (notes != null) {
            Row(
                Modifier.focusRequester(notesFocus).focusProperties { up = rowFocus }
                    .clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { open = !open }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (open) "Hide Notes" else "Notes", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft)
                Icon(if (open) ApIcons.ArrowUp else ApIcons.ArrowDown, null, tint = AccentSoft, modifier = Modifier.size(14.dp))
            }
            AnimatedVisibility(open) { Text(notes, fontSize = 13.sp) }
        }
    }
}

/** Outlined button shaped like the Download button, for the Source link. */
@Composable
private fun SourceButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.height(44.dp).clip(shape).border(1.5.dp, SitePink.copy(alpha = 0.7f), shape).padFocus(shape).clickable(onClick = onClick).padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("Source", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

/** Checks the install permission first (Android asks once), then downloads [apk] in the background. */
private fun startDownload(context: android.content.Context, game: Game, apk: games.androidports.app.ApkAsset, version: String? = null) {
    val installer = games.androidports.app.ApkInstaller
    if (!installer.canInstall(context)) {
        android.widget.Toast.makeText(context, "Allow PORTAL to install apps, then tap Install again.", android.widget.Toast.LENGTH_LONG).show()
        installer.askPermission(context)
        return
    }
    installer.download(context, game, apk, version)
}

/**
 * The Download button for GitHub ports: grabs the latest release's APK for this phone's CPU and opens the installer.
 * While it runs the button fills up with the progress; tap again to pause, and again to resume. Falls back to the browser if no APK is found.
 */
@Composable
private fun InAppDownloadButton(game: Game, idleLabel: String = "Install", highlight: Boolean = false) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val states by games.androidports.app.ApkInstaller.states.collectAsState()
    val st = states[game.id]
    var finding by remember(game.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val progress = (st as? games.androidports.app.DownloadState.Running)?.progress
    val label = when {
        finding -> "Finding APK…"
        st is games.androidports.app.DownloadState.Running -> progress?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading…"
        st is games.androidports.app.DownloadState.Ready -> "Install"
        st is games.androidports.app.DownloadState.Paused -> "Paused" + (st.progress?.let { " ${(it * 100).toInt()}% · Resume" } ?: " · Resume")
        st is games.androidports.app.DownloadState.Failed -> "Retry Install"
        else -> idleLabel
    }
    Box(
        Modifier.width(200.dp).height(44.dp).clip(shape).background(Brush.linearGradient(listOf(Color(0x33808080), Color(0x33808080))))
            .padFocus(shape).clickable(enabled = !finding) {
                when (st) {
                    is games.androidports.app.DownloadState.Running -> games.androidports.app.ApkInstaller.pause(game.id)
                    is games.androidports.app.DownloadState.Paused -> games.androidports.app.ApkInstaller.resume(context, game.id)
                    is games.androidports.app.DownloadState.Ready ->
                        if (!games.androidports.app.ApkInstaller.installAgain(context, st.fileName)) games.androidports.app.ApkInstaller.cancel(game.id)
                    else -> {
                        val ref = game.links.github ?: return@clickable
                        finding = true
                        scope.launch {
                            val fetched = runCatching { games.androidports.app.ReleaseFetcher.load(ref) }
                            finding = false
                            // GitHub didn't answer (most often its limit of 60 checks an hour without an account): say so
                            // and stay here. This used to fall through to opening the release page in the browser.
                            val err = fetched.exceptionOrNull()
                            if (err != null) {
                                games.androidports.app.AppLog.w("Download", "Couldn't get releases for ${game.name} (${ref.owner}/${ref.repo}): ${err.message}")
                                android.widget.Toast.makeText(context, (err.message ?: "Couldn't reach GitHub.") + " Try again in a minute.", android.widget.Toast.LENGTH_LONG).show()
                                return@launch
                            }
                            val releases = fetched.getOrDefault(emptyList())
                            val rel = releases.latestFor(game)
                            // A release with several APKs (64-bit / 32-bit, US / EU / JP...), for an install or an update:
                            // ask which, recommending the best match for this device.
                            if (rel != null && rel.apks.size > 1) {
                                if (games.androidports.app.ApkInstaller.canInstall(context)) games.androidports.app.ApkChooser.ask(context, game, rel, update = highlight)
                                else startDownload(context, game, rel.apks.first(), rel.tag)
                                return@launch
                            }
                            val apk = rel?.let { games.androidports.app.ApkInstaller.pickApk(it.apks) }
                            if (apk != null) startDownload(context, game, apk, rel?.tag)
                            else {
                                // The newest releases have no APK this app can install (e.g. only a zip): the page it's on.
                                games.androidports.app.AppLog.w("Download", "No installable APK in ${ref.owner}/${ref.repo} releases (${releases.size} with files): opening the download page")
                                game.links.download?.let { context.openUrl(it) }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // The gradient grows across the button as the download progresses (full when idle or done).
        val fill = when {
            st is games.androidports.app.DownloadState.Running -> progress ?: 0.08f
            st is games.androidports.app.DownloadState.Paused -> st.progress ?: 0.08f
            else -> 1f
        }
        val shown by androidx.compose.animation.core.animateFloatAsState(fill, label = "dl")
        Box(Modifier.fillMaxWidth(shown).height(44.dp).background(if (highlight) Brush.linearGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5A4))) else ButtonBrush))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp))
    }
    (st as? games.androidports.app.DownloadState.Failed)?.let { Text(it.message, color = Pink, fontSize = 12.sp) }
}

/**
 * Screenshots shown big over a dimmed page. Swipe (or D-pad / left stick) through them; tap outside the picture, or
 * press A or B, to go back.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ScreenshotViewer(urls: List<String?>, start: Int, onClose: () -> Unit) {
    // The page's selector stays hidden behind the picture while it's open, so it doesn't distract.
    HidePageSelector()
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = start.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) { urls.size }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { focus.requestFocus() } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        // A darker backdrop than other popups, blurred but without the frosted grain, so the picture stands out.
        DialogBlurBehind(dim = 0.78f, grain = false)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onClose() } }
                .focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }; true }
                        androidx.compose.ui.input.key.Key.DirectionRight -> { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(urls.size - 1)) }; true }
                        androidx.compose.ui.input.key.Key.ButtonA, androidx.compose.ui.input.key.Key.ButtonB,
                        androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter,
                        androidx.compose.ui.input.key.Key.Back, androidx.compose.ui.input.key.Key.Escape -> { onClose(); true }
                        else -> false
                    }
                }
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            // Pinch to zoom (double tap zooms in or out); while zoomed in, swiping moves the picture, not to the next one.
            var zoomed by remember { mutableStateOf(false) }
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 28.dp),
                pageSpacing = 14.dp,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                ZoomableBox(Modifier.fillMaxWidth(), active = pager.currentPage == page, onZoomed = { zoomed = it }) {
                    AsyncImage(
                        model = urls[page], contentDescription = null, contentScale = ContentScale.Fit,
                        // (Taps on the picture itself don't close it: the zoom box takes them, for double taps.)
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
            // Close button in the corner (touch); A / B / Back still close it with a controller.
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(44.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            if (urls.size > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    urls.indices.forEach { i ->
                        Box(Modifier.size(if (i == pager.currentPage) 9.dp else 6.dp).clip(RoundedCornerShape(50)).background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.4f)))
                    }
                }
            }
        }
    }
}
