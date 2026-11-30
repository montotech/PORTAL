package games.androidports.app.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.focusProperties
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import games.androidports.app.GridSize
import games.androidports.app.Settings
import games.androidports.app.ThemeMode
import games.androidports.app.VibrationTarget

/** First-launch setup: a window over the Home screen with a few quick choices. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SetupScreen(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    deviceCandidate: games.androidports.core.Handheld? = null,
    deviceImage: (games.androidports.core.Handheld) -> String? = { null },
    catalog: games.androidports.core.Catalog? = null,
    /** Detection is still running: show "Checking device…" rather than asking the user to pick. */
    checkingDevice: Boolean = false,
) {
    val ap = LocalAp.current
    val deviceDark = isSystemInDarkTheme()
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    // Null = Off; otherwise where the vibration goes.
    var vib by remember { mutableStateOf<VibrationTarget?>(VibrationTarget.Device) }
    var strength by remember { mutableStateOf(settings.vibrationStrength) }
    var premium by remember { mutableStateOf(settings.showPremium) }
    var suggested by remember { mutableStateOf(settings.showSuggested) }
    // "Is this your device?": optional, nothing chosen until the user taps Yes or No. Applied when they tap Done.
    var candidate by remember { mutableStateOf<games.androidports.core.Handheld?>(null) }
    if (candidate == null && deviceCandidate != null) candidate = deviceCandidate
    var isMine by remember { mutableStateOf<Boolean?>(null) }
    var picking by remember { mutableStateOf(false) }
    // "My device isn't listed": nothing is matched, and the guess (if any) is set aside.
    var notListed by remember { mutableStateOf(false) }
    // Controller: asked, not assumed. Yes reveals the style choice.
    var usesPad by remember { mutableStateOf<Boolean?>(null) }
    var padStyle by remember { mutableStateOf(settings.controllerStyle) }
    var padTones by remember { mutableStateOf(settings.buttonTones) }
    var confirmSkip by remember { mutableStateOf(false) }
    // Done with permissions still to set up: a prompt offers to go back to them or carry on into the app.
    var missingPerms by remember { mutableStateOf<List<String>>(emptyList()) }
    val permsCard = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val setupScope = androidx.compose.runtime.rememberCoroutineScope()
    val setupContext = androidx.compose.ui.platform.LocalContext.current

    // Leaving: the window drops away and fades, then setup is marked done and Home builds itself in behind (Intro.kt).
    val leave = remember { androidx.compose.animation.core.Animatable(0f) }
    val leaveThen: (() -> Unit) -> Unit = { then ->
        setupScope.launch {
            leave.animateTo(1f, androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.FastOutLinearInEasing))
            then()
        }
    }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        // Only a light dim: behind the window is just the app's animated background (the Home page stays hidden until
        // setup is done), and it should show.
        DialogBlurBehind(radius = 0, dim = 0.2f)
        // The setup window is its own window: sticks need handing over here (left stick moves, right stick scrolls).
        PopupStickNav()
        // (Created up here so Skip can tell whether the cards are scrolled.)
        val setupScroll = rememberScrollState()
        FocusRingHost {
        Surface(
            shape = RoundedCornerShape(24.dp), color = ap.sheetBg, contentColor = ap.text,
            modifier = Modifier
                .graphicsLayer { translationY = leave.value * size.height * 1.1f; alpha = 1f - leave.value }
                .padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth().widthIn(max = if (landscape) 680.dp else 440.dp),
        ) {
            Column(Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // A calm start while the app finishes settling in: "Welcome", then "To" fade in, then the wordmark
                        // plays its entrance (PORT and the L come into focus, then the /\ draws itself).
                        val welcomeIn = remember { androidx.compose.animation.core.Animatable(0f) }
                        val toIn = remember { androidx.compose.animation.core.Animatable(0f) }
                        var logoGo by remember { mutableStateOf(false) }
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            // One after another, never overlapping: Welcome, then To, then the wordmark, each starting
                            // only once the one before has finished (even if a slow first frame holds things up).
                            kotlinx.coroutines.delay(450)
                            welcomeIn.animateTo(1f, androidx.compose.animation.core.tween(400))
                            toIn.animateTo(1f, androidx.compose.animation.core.tween(400))
                            logoGo = true
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            GradientTitle("Welcome", 20.sp, Modifier.graphicsLayer { alpha = welcomeIn.value; translationY = (1f - welcomeIn.value) * 6.dp.toPx() })
                            GradientTitle("To", 20.sp, Modifier.graphicsLayer { alpha = toIn.value; translationY = (1f - toIn.value) * 6.dp.toPx() })
                        }
                        PortalWordmark(22.sp, animateIn = true, startDelayMs = 50, play = logoGo)
                    }
                    Text(
                        "Skip", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Muted,
                        // With a controller, Up only reaches Skip once the cards are scrolled back to the top (Portlin's
                        // greeting showing); before that, Up scrolls them up.
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .focusProperties { canFocus = setupScroll.value == 0 }
                            .padFocus(RoundedCornerShape(50))
                            .clickable { confirmSkip = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                if (confirmSkip) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { confirmSkip = false },
                        containerColor = ap.sheetBg,
                        title = { Text("Skip setup?") },
                        text = { Text("PORTAL will use the default settings. You can change any of them later in Settings.", color = Muted) },
                        confirmButton = { TextButton({ confirmSkip = false; leaveThen { onChange { it.copy(setupDone = true) } } }) { Text("Skip") } },
                        dismissButton = { TextButton({ confirmSkip = false }) { Text("Go Back") } },
                    )
                }
                // The selector stays inside the scrolling cards, never over the title bar or the Done button.
                RingViewport(Modifier.weight(1f, fill = false)) {
                val setupFocus = androidx.compose.ui.platform.LocalFocusManager.current
                val setupScope = androidx.compose.runtime.rememberCoroutineScope()
                val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 140.dp.toPx() }
                Column(
                    Modifier.heightIn(max = if (landscape) 300.dp else 520.dp)
                        // D-pad past the last thing that can be highlighted keeps scrolling the cards.
                        .onKeyEvent { e ->
                            val dn = e.key == androidx.compose.ui.input.key.Key.DirectionDown
                            if (!dn && e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onKeyEvent false
                            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent true
                            val moved = setupFocus.moveFocus(if (dn) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up)
                            // Nothing further up in the cards: glide back to the top first (then Up again reaches Skip).
                            if (!moved) setupScope.launch { if (dn) setupScroll.animateScrollBy(stepPx) else setupScroll.animateScrollTo(0) }
                            true
                        }
                        .verticalScroll(setupScroll).padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Portlin, the Setup Wizard, scrolls with the cards.
                    PortlinGuide("Greetings traveler! I'm Portlin, the Setup Wizard. Let's get your device ready.", compact = landscape)
                    // Tapping a theme switches the app right away, so the choice can be seen behind the window.
                    // First: which device is this? Asked, never answered for the user, and optional.
                    Card("Your Device") {
                        val h = candidate
                        if (h != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                coil.compose.AsyncImage(
                                    model = deviceImage(h), contentDescription = h.name, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).deviceBackdrop().padding(3.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text("Are you using this device?", fontSize = 12.sp, color = Muted)
                                    Text(h.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(true to "Yes", false to "No").forEach { (v, label) ->
                                    Pill(label, isMine == v, { isMine = if (isMine == v) null else v }, Modifier.weight(1f))
                                }
                            }
                            if (isMine == false && catalog != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill("Pick from the list", false, { notListed = false; picking = true }, Modifier.weight(1f), compact = true)
                                Pill("My device isn't listed", notListed, { notListed = !notListed; if (notListed && candidate != null) isMine = false }, Modifier.weight(1f), compact = true)
                            }
                            }
                        } else if (checkingDevice) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = AccentSoft, strokeWidth = 2.dp)
                                Text("Checking device…", fontSize = 13.sp, color = Muted)
                            }
                        } else {
                            // (Without the catalog yet, e.g. no connection, there's no list to pick from: just the
                            // second choice, so setup can carry on.)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (catalog != null) Pill("Pick from the list", false, { notListed = false; picking = true }, Modifier.weight(1f), compact = true)
                                Pill("My device isn't listed", notListed, { notListed = !notListed; if (notListed && candidate != null) isMine = false }, Modifier.weight(1f), compact = true)
                            }
                        }
                    }
                    if (picking && catalog != null) {
                        DevicePickerDialog(catalog, candidate?.takeIf { isMine == true }?.id, onPick = { h ->
                            picking = false
                            if (h != null) { candidate = h; isMine = true; notListed = false }
                        }, onDismiss = { picking = false })
                    }
                    Card("Controller") {
                        Text("Are you using a controller?", fontSize = 13.sp, color = Muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(true to "Yes", false to "No").forEach { (v, label) ->
                                Pill(label, usesPad == v, { usesPad = if (usesPad == v) null else v }, Modifier.weight(1f))
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(usesPad == true) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Which style?", fontSize = 13.sp, color = Muted)
                                ControllerStyleChoices(
                                    padStyle, { st -> padTones[st] ?: games.androidports.app.ButtonTone.Color },
                                    onStyle = { padStyle = it }, onTone = { st, t -> padTones = padTones + (st to t) },
                                )
                            }
                        }
                    }
                    // For You: optional. Picks made here show up straight away on the User page.
                    if (catalog != null) Card("For You") {
                        Text("Select the types of games you like playing to see recommended ports.", fontSize = 13.sp, color = Muted)
                        // Same row as Your Interests on the User page.
                        InterestsCard(
                            catalog, settings.favoriteSystems, settings.favoriteGenres, settings.favoritePerspectives,
                            onChange = { sys, gen, per -> onChange { it.copy(favoriteSystems = sys, favoriteGenres = gen, favoritePerspectives = per) } },
                            modifier = Modifier,
                        )
                    }
                    // The same two switches as the top of Settings.
                    Card("Ports") {
                        // Named and described exactly as in Settings.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Premium Ports", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Include official ports in lists, rails and search.", fontSize = 12.sp, color = Muted)
                            }
                            GradientSwitch(premium, { premium = it })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Suggested Ports", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Ports picked for this device on the User tab.", fontSize = 12.sp, color = Muted)
                            }
                            GradientSwitch(suggested, { suggested = it }, brush = ButtonBrush)
                        }
                    }
                    // Permissions between Ports and Theme.
                    Box(Modifier.bringIntoViewRequester(permsCard)) { Card("Permissions", important = true) { PermissionsChoices() } }
                    Card("Theme") {
                        ThemeChoices(settings, onChange)
                        // Potato Mode, live like the theme: on by itself for low-powered devices until it's switched.
                        val potatoCtx = androidx.compose.ui.platform.LocalContext.current
                        val lowPowered = remember { games.androidports.app.Potato.lowPowered(potatoCtx) }
                        val potatoOn = when (settings.potatoMode) {
                            games.androidports.app.PotatoMode.On -> true
                            games.androidports.app.PotatoMode.Off -> false
                            games.androidports.app.PotatoMode.Auto -> lowPowered
                        }
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Potato Mode", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Reduces fancy effects for a better experience on low-powered devices." + if (lowPowered) " Recommended for this device." else "",
                                    fontSize = 12.sp, color = Muted,
                                )
                            }
                            GradientSwitch(potatoOn, { v -> onChange { it.copy(potatoMode = if (v) games.androidports.app.PotatoMode.On else games.androidports.app.PotatoMode.Off) } }, brush = ButtonBrush)
                        }
                    }
                    // Live too: the covers on the Home screen behind the window resize as you pick.
                    Card("Cover Size") { CoverSizeChoices(settings.gridSize) { g -> onChange { it.copy(gridSize = g) } } }
                    Card("Vibration") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val opts = listOf<Pair<String, VibrationTarget?>>("Off" to null, "Device" to VibrationTarget.Device, "Controller" to VibrationTarget.Controller, "Both" to VibrationTarget.Both)
                            opts.forEach { (label, t) ->
                                val on = vib == t
                                VisualChoice(label, on, { vib = t }, Modifier.weight(1f)) {
                                    val tint = if (on) SitePink else ap.muted
                                    Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                                        when (t) {
                                            null -> Box(contentAlignment = Alignment.Center) {
                                                androidx.compose.material3.Icon(ApIcons.Smartphone, null, tint = tint.copy(alpha = 0.6f), modifier = Modifier.size(26.dp))
                                                Canvas(Modifier.size(26.dp)) { drawLine(tint, Offset(2f, size.height - 2f), Offset(size.width - 2f, 2f), strokeWidth = 2.5.dp.toPx()) }
                                            }
                                            VibrationTarget.Device -> androidx.compose.material3.Icon(ApIcons.Smartphone, null, tint = tint, modifier = Modifier.size(26.dp))
                                            VibrationTarget.Controller -> androidx.compose.material3.Icon(ApIcons.Controller, null, tint = tint, modifier = Modifier.size(28.dp))
                                            VibrationTarget.Both -> Row(verticalAlignment = Alignment.CenterVertically) {
                                                androidx.compose.material3.Icon(ApIcons.Smartphone, null, tint = tint, modifier = Modifier.size(20.dp))
                                                androidx.compose.material3.Icon(ApIcons.Controller, null, tint = tint, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (vib != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Strength", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text("${(strength * 100).toInt()}%", color = Muted, fontSize = 13.sp)
                            }
                            VibrationStrengthSlider(strength, vib ?: VibrationTarget.Device, { strength = it })
                        }
                    }
                }
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                    val finish: () -> Unit = { leaveThen {
                        onChange {
                            it.copy(
                                vibration = vib != null,
                                vibrationTarget = vib ?: it.vibrationTarget, vibrationStrength = strength, showPremium = premium, showSuggested = suggested, setupDone = true,
                                controllerStyle = if (usesPad == true) padStyle else it.controllerStyle,
                                buttonTones = if (usesPad == true) padTones else it.buttonTones,
                                myDeviceId = if (notListed) null else if (isMine == true) candidate?.id ?: it.myDeviceId else it.myDeviceId,
                                notMyDevice = if (isMine == false && candidate != null) it.notMyDevice + candidate!!.id else it.notMyDevice,
                            )
                        }
                    } }
                    GradientButton("Done", {
                        // Anything under Permissions still not set up?
                        val missing = buildList {
                            if (!games.androidports.app.PortUpdates.notificationsAllowed(setupContext)) add("Notifications")
                            if (!games.androidports.app.ApkInstaller.canInstall(setupContext)) add("Installing ports in the app")
                            if (games.androidports.app.GameFiles.folderName == null) add("Game Files folder")
                        }
                        if (missing.isEmpty()) finish() else missingPerms = missing
                    }, Modifier.fillMaxWidth())
                    if (missingPerms.isNotEmpty()) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { missingPerms = emptyList() },
                            containerColor = ap.sheetBg,
                            title = { Text("Are you ready?") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("These aren't set up yet. You can update them later in the Settings:", color = Muted)
                                    missingPerms.forEach { m ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(SiteAmber))
                                            Text(m, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        }
                                    }
                                }
                            },
                            // Two full buttons side by side: Go back (to the Permissions card) and Continue (into the app).
                            confirmButton = {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val pill = RoundedCornerShape(12.dp) // same shape as the Continue button
                                    Box(
                                        Modifier.weight(1f).height(44.dp).clip(pill).border(1.dp, ap.outline, pill).padFocus(pill)
                                            .clickable {
                                                missingPerms = emptyList()
                                                setupScope.launch { runCatching { permsCard.bringIntoView() } }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) { Text("Go back", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                                    GradientButton("Continue", { missingPerms = emptyList(); finish() }, Modifier.weight(1f))
                                }
                            },
                        )
                    }
                }
            }
        }
            }
    }
}

/** Dark / Light / Match Device pills with colour swatches. Tapping one switches the theme straight away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeChoices(settings: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoicePill("Dark", settings.theme == ThemeMode.Dark, { onChange { it.copy(theme = ThemeMode.Dark) } }) { Bubble(Color(0xFF14101F), Color(0xFF14101F)) }
        ChoicePill("Light", settings.theme == ThemeMode.Light, { onChange { it.copy(theme = ThemeMode.Light) } }) { Bubble(Color.White, Color.White) }
        ChoicePill("Match Device", settings.theme == ThemeMode.System, { onChange { it.copy(theme = ThemeMode.System) } }) {
            Bubble(Color.White, Color(0xFF14101F))
        }
    }
}

/** Three tiles with a cover-shaped rectangle that grows from Compact to Large. */
@Composable
fun CoverSizeChoices(selected: GridSize, onPick: (GridSize) -> Unit) {
    val ap = LocalAp.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GridSize.entries.forEachIndexed { i, g ->
            VisualChoice(g.label, selected == g, { onPick(g) }, Modifier.weight(1f)) {
                val h = listOf(26.dp, 34.dp, 44.dp)[i]
                Box(
                    Modifier.size(width = h * 0.75f, height = h).clip(RoundedCornerShape(4.dp))
                        .background(if (selected == g) ButtonBrush else Brush.verticalGradient(listOf(ap.muted.copy(alpha = 0.5f), ap.muted.copy(alpha = 0.3f)))),
                )
            }
        }
    }
}

/** A tile with a small picture above its name; the chosen one gets the pink/purple gradient outline and tint. */
@Composable
internal fun VisualChoice(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, graphic: @Composable () -> Unit) {
    val ap = LocalAp.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) Brush.linearGradient(listOf(SitePink.copy(alpha = 0.16f), SitePurple.copy(alpha = 0.16f))) else Brush.linearGradient(listOf(ap.tagBg, ap.tagBg)))
            .border(if (selected) 2.dp else 1.dp, if (selected) ButtonBrush else Brush.linearGradient(listOf(ap.outline, ap.outline)), shape)
            .padFocus(shape).clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.height(46.dp), contentAlignment = Alignment.BottomCenter) { graphic() }
        Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

/**
 * The four face buttons in their diamond, the way they're printed on the pad: A at the bottom on Xbox, on the right
 * on Nintendo (whose pads report each button by its printed letter).
 */
@Composable
internal fun FaceButtons(style: games.androidports.app.ControllerStyle, tone: games.androidports.app.ButtonTone? = null) {
    val b = 17.dp
    // Nintendo pads print X on top, Y left, A right and B at the bottom.
    val nin = style == games.androidports.app.ControllerStyle.Nintendo
    Box(Modifier.size(46.dp)) {
        PadGlyph(games.androidports.app.PadButton.Y, style, b, Modifier.align(if (nin) Alignment.CenterStart else Alignment.TopCenter), tone)
        PadGlyph(games.androidports.app.PadButton.X, style, b, Modifier.align(if (nin) Alignment.TopCenter else Alignment.CenterStart), tone)
        PadGlyph(games.androidports.app.PadButton.B, style, b, Modifier.align(if (nin) Alignment.BottomCenter else Alignment.CenterEnd), tone)
        PadGlyph(games.androidports.app.PadButton.A, style, b, Modifier.align(if (nin) Alignment.CenterEnd else Alignment.BottomCenter), tone)
    }
}

/**
 * The three controller styles as picture boxes. Under the chosen one only, a small Color / Mono / Light switch for
 * how its buttons are coloured.
 */
@Composable
internal fun ControllerStyleChoices(
    selected: games.androidports.app.ControllerStyle,
    toneFor: (games.androidports.app.ControllerStyle) -> games.androidports.app.ButtonTone,
    onStyle: (games.androidports.app.ControllerStyle) -> Unit,
    onTone: (games.androidports.app.ControllerStyle, games.androidports.app.ButtonTone) -> Unit,
    modifier: Modifier = Modifier,
) {
    val styles = games.androidports.app.ControllerStyle.entries
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    // The Color / Mono / Light switch grows a little with roomier boxes (a wide landscape setup window, for example).
    val toneScale = (((maxWidth - 16.dp) / 3) / 130.dp).coerceIn(1f, 1.35f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        styles.forEachIndexed { i, st ->
            val on = selected == st
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VisualChoice(st.label, on, { onStyle(st) }, Modifier.fillMaxWidth()) { FaceButtons(st, toneFor(st)) }
                // Grows in and fades in (never clipped: it may reach a little past its box on narrow screens, and the
                // usual expand animation cut its ends off).
                val shown by androidx.compose.animation.core.animateFloatAsState(
                    if (on) 1f else 0f, androidx.compose.animation.core.tween(220), label = "toneSwitch",
                )
                if (shown > 0.001f) Box(
                    Modifier.fillMaxWidth()
                        .layout { m, c ->
                            val p = m.measure(c)
                            layout(p.width, (p.height * shown).toInt()) { p.place(0, 0) }
                        }
                        // Alpha per drawing (no offscreen layer): a layer is clipped to the box's width, which cut the
                        // switch's ends off while it faded.
                        .graphicsLayer { alpha = shown; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                        // Centred under its box, but kept inside the card: when the switch is wider than its box, the
                        // first one lines up with its box's left edge and the last with its right edge (centred, they
                        // reached past the card's edge and were cut off).
                        .wrapContentWidth(
                            when (i) { 0 -> Alignment.Start; styles.lastIndex -> Alignment.End; else -> Alignment.CenterHorizontally },
                            unbounded = true,
                        ),
                ) {
                    ToneSwitch(toneFor(st), toneScale) { onTone(st, it) }
                }
            }
        }
    }
    }
}

/** A small, quiet three-way switch: Color, Mono, Light. */
@Composable
private fun ToneSwitch(current: games.androidports.app.ButtonTone, scale: Float = 1f, onPick: (games.androidports.app.ButtonTone) -> Unit) {
    val ap = LocalAp.current
    val pill = RoundedCornerShape(50)
    Row(
        Modifier.clip(pill).background(ap.tagBg).border(1.dp, ap.outline, pill).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        games.androidports.app.ButtonTone.entries.forEach { t ->
            val on = t == current
            Text(
                t.label,
                fontSize = (10f * scale).sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                color = if (on) Color.White else ap.muted,
                modifier = Modifier.clip(pill)
                    .background(if (on) ButtonBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .padFocus(pill).clickable { onPick(t) }
                    .padding(horizontal = 7.dp * scale, vertical = 3.dp * scale),
            )
        }
    }
}

/** A small round swatch; two different colors make it half and half. */
@Composable
private fun Bubble(left: Color, right: Color) {
    val ap = LocalAp.current
    Canvas(Modifier.size(16.dp).clip(CircleShape).border(1.dp, ap.outline, CircleShape)) {
        drawRect(left, Offset.Zero, Size(size.width / 2f, size.height))
        drawRect(right, Offset(size.width / 2f, 0f), Size(size.width / 2f, size.height))
    }
}

/** Pill with a leading swatch. Selected = the pink/purple gradient with white text (readable in light mode too). */
@Composable
private fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit, swatch: @Composable () -> Unit) {
    val ap = LocalAp.current
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) ButtonBrush else Brush.linearGradient(listOf(ap.tagBg, ap.tagBg)))
            .padFocus(RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        swatch()
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.White else ap.text, maxLines = 1)
    }
}

@Composable
private fun Card(title: String, important: Boolean = false, content: @Composable () -> Unit) {
    // The important card (Permissions) gets a warm yellow wash and edge, so it stands out a little from the rest.
    val amber = Color(0xFFFACC15)
    Column(
        Modifier.fillMaxWidth().clip(CardShape)
            .background(LocalAp.current.tagBg)
            .then(
                if (important) Modifier.background(Brush.linearGradient(listOf(amber.copy(alpha = 0.16f), amber.copy(alpha = 0.05f))))
                    .border(1.5.dp, amber.copy(alpha = 0.55f), CardShape)
                else Modifier,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (important) amber else AccentSoft)
        content()
    }
}

/**
 * Two optional permissions, each explained in a line with its own Allow button: update notifications (Android 13+) and
 * installing ports from inside the app. Shows a tick once allowed; re-checks when the user comes back from Settings.
 */
@Composable
private fun PermissionsChoices() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var notify by remember { mutableStateOf(games.androidports.app.PortUpdates.notificationsAllowed(context)) }
    var install by remember { mutableStateOf(games.androidports.app.ApkInstaller.canInstall(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        notify = games.androidports.app.PortUpdates.notificationsAllowed(context)
        install = games.androidports.app.ApkInstaller.canInstall(context)
        onPauseOrDispose { }
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok -> notify = ok }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Android only lets the user take these back themselves, so Reset opens the matching page in Android's settings
        // (the tick updates when they come back).
        PermissionRow(
            "Allow Notifications", "Allows notifications for port updates and app releases to be enabled.", notify,
            onReset = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        ) {
            if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
        PermissionRow(
            "Install ports in the app", "Install and update ports directly from the app.", install,
            onReset = { runCatching { games.androidports.app.ApkInstaller.askPermission(context) } },
        ) {
            games.androidports.app.ApkInstaller.askPermission(context)
        }
        GameFilesFolderRow()
    }
}

/** Game Files folder, same as Settings → Game Files: pick it once and ports that need game files find theirs. */
@Composable
private fun GameFilesFolderRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { games.androidports.app.GameFiles.load(ctx) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) games.androidports.app.GameFiles.setFolder(ctx, uri) }
    val folder = games.androidports.app.GameFiles.folderName
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Game Files folder", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (folder == null) "Pick where you keep your game files, and ports that need them find theirs automatically."
                else "Using $folder",
                fontSize = 12.sp, color = Muted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (folder == null) "Choose" else "Change", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (folder == null) Color.White else AccentSoft,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .then(if (folder == null) Modifier.background(ButtonBrush) else Modifier)
                    .padFocus(RoundedCornerShape(50)).clickable { pick.launch(null) }.padding(horizontal = 16.dp, vertical = 7.dp),
            )
            // Forgetting the folder needs no trip to Android's settings: it's undone right here.
            if (folder != null) ResetLink { games.androidports.app.GameFiles.clearFolder(ctx) }
        }
    }
}

/** A small, quiet "Reset" under an allowed permission; selectable with a controller like any button. */
@Composable
private fun ResetLink(onClick: () -> Unit) {
    Text(
        "Reset", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Muted,
        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun PermissionRow(title: String, detail: String, granted: Boolean, onReset: () -> Unit, onAllow: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 12.sp, color = Muted)
        }
        if (granted) {
            Column(horizontalAlignment = Alignment.End) {
                Text("✓ Allowed", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SiteGreen)
                ResetLink(onReset)
            }
        } else {
            Text(
                "Allow", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).padFocus(RoundedCornerShape(50))
                    .clickable(onClick = onAllow).padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    }
}

/** Portlin, the Setup Wizard: a small companion at the top of setup with a speech bubble. */
@Composable
private fun PortlinGuide(line: String, compact: Boolean, modifier: Modifier = Modifier) {
    val ap = LocalAp.current
    // A slow idle bob so he feels alive.
    val bob = androidx.compose.animation.core.rememberInfiniteTransition(label = "portlin")
    val dy by bob.animateFloat(
        0f, -3f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "bob",
    )
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(games.androidports.app.R.drawable.portlin), contentDescription = "Portlin, the Setup Wizard",
            modifier = Modifier.height(if (compact) 58.dp else 76.dp).graphicsLayer { translationY = dy * density },
        )
        // Bubble with a small tail pointing at Portlin.
        val bubble = ap.tagBg
        Canvas(Modifier.size(width = 8.dp, height = 14.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply { moveTo(size.width, 0f); lineTo(0f, size.height / 2f); lineTo(size.width, size.height); close() }
            drawPath(path, bubble)
        }
        Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(bubble).padding(horizontal = 12.dp, vertical = 9.dp)) {
            androidx.compose.animation.AnimatedContent(
                line,
                transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)) },
                label = "portlinLine",
            ) { t -> Text(t, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium) }
        }
    }
}
