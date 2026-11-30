package games.androidports.app.ui

import games.androidports.app.saverTimeout
import games.androidports.app.saverStyle
import games.androidports.app.Potato
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer

import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import games.androidports.app.PadAction
import games.androidports.app.PadButton
import games.androidports.app.PadMap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.Color
import games.androidports.app.ControllerStyle
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import games.androidports.app.VibrationTarget
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.GridSize
import games.androidports.app.Settings
import games.androidports.app.ThemeMode

private const val SITE = "https://www.androidports.games"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    catalogVersion: String?,
    syncing: Boolean,
    onRefresh: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Room at the bottom so the last rows clear the dock (and the corner button): about two rows more in portrait with
    // the dock at the bottom, a little in landscape.
    val bottomRoom = DockClearance + if (LocalLogoInTopBar.current) 112.dp else 48.dp
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomRoom)) {
        // Grouped cards: a small label above each group, and each group one card with thin lines between its rows.
        // The big picture pickers open in a sheet from a one-line row showing the current choice.
        var sheet by remember { mutableStateOf<String?>(null) }
        val potatoContext = androidx.compose.ui.platform.LocalContext.current

        // App: PORTAL's own version, and whether a newer one is out (AppUpdate.kt; Update Available opens the same
        // update as the badge on Home), then the port update notifications switch.
        GroupLabel("App", top = 10.dp)
        // Update Notifications: PORTAL's own switch. Turning it on without Android's notification permission asks for
        // that too (Android 13+), with the same popup as Settings › Permissions.
        val notifyContext = androidx.compose.ui.platform.LocalContext.current
        val askNotify = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { }
        Group(
            { AppVersionRow() },
            {
                ToggleRow("Update Notifications", "A quiet notification when an installed port has an update.", games.androidports.app.PortUpdates.notifyOn, brush = ButtonBrush) { v ->
                    games.androidports.app.PortUpdates.setNotifyOn(notifyContext, v)
                    if (v && android.os.Build.VERSION.SDK_INT >= 33 && !games.androidports.app.PortUpdates.notificationsAllowed(notifyContext)) {
                        runCatching { askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                    }
                }
            },
        )

        GroupLabel("Ports")
        Group(
            // Their own coloured switches, as before: amber-pink for Premium, the app's pink-purple for Suggested.
            { ToggleRow("Premium Ports", "Include official ports released from licensed publishers.", settings.showPremium, brush = PremiumBrush) { v -> onChange { it.copy(showPremium = v) } } },
            { ToggleRow("Suggested Ports", "Picks for this device on the User tab.", settings.showSuggested, brush = ButtonBrush) { v -> onChange { it.copy(showSuggested = v) } } },
        )

        GroupLabel("Appearance")
        val lowPowered = remember { Potato.lowPowered(potatoContext) }
        val potatoOn = when (settings.potatoMode) {
            games.androidports.app.PotatoMode.On -> true
            games.androidports.app.PotatoMode.Off -> false
            games.androidports.app.PotatoMode.Auto -> lowPowered
        }
        // Second screen (CompanionScreen.kt): offered on every device, in case a dual-screen one isn't recognised, but
        // only on by default where a second screen was found.
        val hasSecondScreen = remember {
            var c: android.content.Context? = potatoContext
            while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
            CompanionHost.available(c as? android.app.Activity)
        }
        fun dockLabel(p: games.androidports.app.DockPosition) = if (p == games.androidports.app.DockPosition.Top) "Top" else "Bottom"
        // Rows that open a choice first, then the switches.
        Group(
            {
                val theme = when (settings.theme) { ThemeMode.Dark -> "Dark"; ThemeMode.Light -> "Light"; ThemeMode.System -> "Match Device" }
                ValueRow("Theme", theme) { sheet = "theme" }
            },
            { ValueRow("Cover Size", settings.gridSize.label) { sheet = "cover" } },
            {
                val bgValue = listOfNotNull("Animated".takeIf { settings.animatedBackground }, "Game Art".takeIf { settings.backgroundArt })
                    .joinToString(" · ").ifEmpty { "Plain" }
                ValueRow("Background", bgValue) { sheet = "background" }
            },
            {
                ValueRow("Screensaver", settings.saverTimeout(CompanionState.hasSecondScreen).let { t -> if (t == 0) "Disabled" else "${settings.saverStyle(games.androidports.app.Potato.on).label} · ${saverTimeoutLabel(t)}" }) { sheet = "saver" }
            },
            {
                // Notch Correction and Ultra Wide, in their own small sheet.
                val corrections = listOfNotNull("Notch".takeIf { settings.notchCorrection }, "Ultra Wide".takeIf { settings.ultrawide })
                    .joinToString(" · ").ifEmpty { "Off" }
                ValueRow("Corrections", corrections) { sheet = "corrections" }
            },
            {
                // Until the switch is touched it follows the device (on for low-powered ones); then it stays as set.
                ToggleRow(
                    "Potato Mode",
                    "Reduces fancy effects for a better experience on low-powered devices." + if (lowPowered) " Recommended for this device." else "",
                    potatoOn,
                ) { v -> onChange { it.copy(potatoMode = if (v) games.androidports.app.PotatoMode.On else games.androidports.app.PotatoMode.Off) } }
            },
            {
                ToggleRow("Second Screen", "Enables second screen display for dual-screen devices like AYN Thor.", settings.companionScreen ?: hasSecondScreen) { v -> onChange { it.copy(companionScreen = v) } }
            },
        )

        GroupLabel("Navigate")
        val haptics = LocalHaptics.current
        Group(
            { Box(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) { Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { LaunchPageRow(settings.launchPage) { name -> onChange { it.copy(launchPage = name) } } } } },
            // Rearranging the dock happens over the app itself (DockOrderEditor), lit up where the dock is.
            { ValueRow("Dock Order", if (settings.dockOrder.isEmpty()) "Default" else "Custom") { DockOrderEdit.open = true } },
            { ValueRow("Dock Position", "${dockLabel(settings.dockPortrait)} · ${dockLabel(settings.dockLandscape)}") { sheet = "dock" } },
            { ToggleRow("Vibration", "Haptic feedback as you navigate the app.", settings.vibration) { v -> onChange { it.copy(vibration = v) } } },
            if (settings.vibration) ({
                ValueRow("Vibration Options", "${settings.vibrationTarget.label.substringBefore(" Only")} · ${(settings.vibrationStrength * 100).toInt()}%") { sheet = "vibration" }
            }) else null,
        )

        GroupLabel("Controller")
        var remapping by remember { mutableStateOf<PadAction?>(null) }
        val pad = settings.padMap()
        Group(
            {
                Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)) {
                    ControllerStyleChoices(
                        settings.controllerStyle, settings::toneFor,
                        onStyle = { st -> onChange { it.withControllerStyle(st) } },
                        onTone = { st, t -> onChange { it.copy(buttonTones = it.buttonTones + (st to t)) } },
                        modifier = Modifier.widthIn(max = 420.dp),
                    )
                }
            },
            { ValueRow("Button Mapping", if (settings.hasCustomControls()) "Custom" else "Default") { sheet = "mapping" } },
        )

        GroupLabel("Game Files")
        val ctx = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(Unit) { games.androidports.app.GameFiles.load(ctx) }
        val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
        ) { uri -> if (uri != null) games.androidports.app.GameFiles.setFolder(ctx, uri) }
        val addFolder = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
        ) { uri -> if (uri != null) games.androidports.app.GameFiles.addFolder(ctx, uri) }
        val folder = games.androidports.app.GameFiles.folderName
        // The first folder is changed from its own row; any more each get a row of their own to take them off again.
        val extra = remember(folder) { games.androidports.app.GameFiles.trees(ctx).drop(1) }
        val firstName = remember(folder) { games.androidports.app.GameFiles.treeUri(ctx)?.let(games.androidports.app.GameFiles::nameOf) }
        Group(
            { ValueRow("Game Files Folder", firstName ?: "Choose…") { pickFolder.launch(null) } },
            *extra.map<android.net.Uri, (@Composable () -> Unit)?> { t ->
                { ValueRow("Also Searching", games.androidports.app.GameFiles.nameOf(t) + " · Remove") { games.androidports.app.GameFiles.removeFolder(ctx, t) } }
            }.toTypedArray(),
            if (folder != null) ({ ValueRow("Add Another Folder", "Choose…") { addFolder.launch(null) } }) else null,
            if (folder != null) ({
                val files = games.androidports.app.GameFiles.index.count { !it.isDir }
                ValueRow("Rescan", if (games.androidports.app.GameFiles.scanning) "Scanning…" else "$files files") {
                    if (!games.androidports.app.GameFiles.scanning) games.androidports.app.GameFiles.rescan(ctx)
                }
            }) else null,
        )
        GroupNote("Ports that need game files find theirs in these folders automatically.")

        // Highlighted the same way as in the setup wizard: a warm yellow wash and edge.
        GroupLabel("Permissions", color = Color(0xFFFACC15))
        Group({ Box(Modifier.padding(14.dp)) { PermissionSettings() } }, important = true)

        GroupLabel("About")
        Group(
            { LinkRow("Report an issue or suggestion") { context.openUrl("$SITE/contact-us") } },
            {
                ValueRow("Catalog", if (syncing) "Refreshing…" else catalogVersion?.let { "v${it.take(8)} · Refresh" } ?: "Not loaded · Refresh") {
                    if (!syncing) onRefresh()
                }
            },
            { LinkRow("Restart PORTAL") { restartApp(context) } },
        )

        GroupLabel("Help")
        Group(
            { LinkRow("How to update ports with Obtainium") { context.openUrl("$SITE/how-to-obtainium") } },
            { LinkRow("FAQs") { context.openUrl("$SITE/faqs") } },
            { LinkRow("Privacy policy") { context.openUrl("$SITE/privacy") } },
            { LinkRow("Terms of use") { context.openUrl("$SITE/terms") } },
            { LinkRow("Affiliate disclosure") { context.openUrl("$SITE/affiliate-disclosure") } },
        )

        GroupLabel("Advanced")
        var confirm by remember { mutableStateOf(false) }
        Group(
            { AnonymousStatsRow() },
            { LinkRow("Share logs") { runCatching { games.androidports.app.AppLog.share(context) } } },
            { ValueRow("Vibration method", haptics?.method?.label ?: "—") { sheet = "haptics" } },
            { LinkRow("Clear data & show setup again") { confirm = true } },
        )
        // How this device identifies itself (for matching it to the catalog).
        GroupNote("Device: ${android.os.Build.MANUFACTURER} · ${android.os.Build.MODEL} · ${android.os.Build.DEVICE}")
        Text("Made with ❤︎ by Monto", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp, top = 18.dp))

        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Clear all data?") },
                text = { Text("Settings, saved ports and installed-app links are wiped, and the setup window opens again.") },
                confirmButton = { TextButton(onClick = { confirm = false; onResetAll() }) { Text("Clear") } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
            )
        }

        // ---- The sheets.
        when (sheet) {
            "theme" -> SettingSheet("Theme", { sheet = null }) { ThemeChoices(settings, onChange) }
            "dock" -> SettingSheet("Dock Position", { sheet = null }) {
                listOf(false to "Portrait", true to "Landscape").forEach { (land, title) ->
                    GroupLabel(title, top = 4.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 360.dp)) {
                        listOf(games.androidports.app.DockPosition.Top, games.androidports.app.DockPosition.Bottom).forEach { pos ->
                            val chosen = (if (land) settings.dockLandscape else settings.dockPortrait) == pos
                            VisualChoice(dockLabel(pos), chosen, {
                                onChange { if (land) it.copy(dockLandscape = pos) else it.copy(dockPortrait = pos) }
                            }, Modifier.weight(1f)) { DockPicture(land, pos == games.androidports.app.DockPosition.Bottom, chosen) }
                        }
                    }
                }
            }
            "background" -> SettingSheet("Background", { sheet = null }) {
                Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg)) {
                    ToggleRow("Animated Background", "A slow moving glow behind the pages.", settings.animatedBackground) { v -> onChange { it.copy(animatedBackground = v) } }
                    HorizontalDivider(color = Muted.copy(alpha = 0.12f), modifier = Modifier.padding(horizontal = 14.dp))
                    ToggleRow("Game Art in the Background", "The chosen game's art, softly faded, behind the pages.", settings.backgroundArt) { v -> onChange { it.copy(backgroundArt = v) } }
                }
            }
            "corrections" -> SettingSheet("Corrections", { sheet = null }) {
                Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg)) {
                    ToggleRow("Notch Correction", "Keeps pages clear of a notch or camera hole.", settings.notchCorrection) { v -> onChange { it.copy(notchCorrection = v) } }
                    HorizontalDivider(color = Muted.copy(alpha = 0.12f), modifier = Modifier.padding(horizontal = 14.dp))
                    ToggleRow("Ultra Wide", "Slimmer dock, search bar, and page tabs for a better experience on Ultra Wide devices.", settings.ultrawide) { v -> onChange { it.copy(ultrawide = v) } }
                }
            }
            "saver" -> SettingSheet("Screensaver", { sheet = null }) {
                GroupLabel("Start After", top = 4.dp)
                val stops = SAVER_TIMEOUTS
                val idx = settings.saverTimeout(CompanionState.hasSecondScreen).let { t -> stops.indexOfFirst { it >= t } }.let { if (it < 0) stops.lastIndex else it }
                TimeoutSlider(idx, stops.map(::saverTimeoutLabel)) { i -> onChange { it.copy(screensaverTimeout = stops[i]) } }
                GroupLabel("Style")
                val styles = games.androidports.app.ScreensaverStyle.entries.filter { it != games.androidports.app.ScreensaverStyle.Disabled }
                Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg)) {
                    styles.forEachIndexed { i, st ->
                        val on = settings.saverStyle(games.androidports.app.Potato.on) == st
                        Row(
                            Modifier.fillMaxWidth().padFocus(CardShape).clickable { onChange { it.copy(screensaver = st) } }.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(st.label, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                            if (on) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, null, tint = AccentSoft, modifier = Modifier.size(18.dp))
                        }
                        if (i < styles.lastIndex) HorizontalDivider(color = Muted.copy(alpha = 0.15f))
                    }
                }
                OutlinedButton(
                    onClick = { if (!CompanionHost.showing) sheet = null; CompanionState.test() },
                    modifier = Modifier.padding(top = 14.dp).fillMaxWidth().padFocus(RoundedCornerShape(50)),
                ) { Text("Test", fontWeight = FontWeight.SemiBold) }
            }
            "cover" -> SettingSheet("Cover Size", { sheet = null }) {
                CoverSizeChoices(settings.gridSize) { g -> onChange { it.copy(gridSize = g) } }
            }
            "vibration" -> SettingSheet("Vibration", { sheet = null }) {
                GroupLabel("Vibrate", top = 4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VibrationTarget.entries.forEach { t ->
                        Pill(t.label, settings.vibrationTarget == t, { onChange { it.copy(vibrationTarget = t) }; haptics?.perform(Haptic.Select) }, compact = true)
                    }
                }
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Strength", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${(settings.vibrationStrength * 100).toInt()}%", color = Muted, fontSize = 13.sp)
                }
                // Snaps to 0, 25, 50, 75 and 100%; each step plays a sample, and Test plays it again.
                VibrationStrengthSlider(settings.vibrationStrength, settings.vibrationTarget, { v -> onChange { it.copy(vibrationStrength = v) } })
            }
            "mapping" -> SettingSheet("Button Mapping", { sheet = null }) {
                // Only shown once something has been changed from this controller style's defaults.
                if (settings.hasCustomControls()) {
                    OutlinedButton(modifier = Modifier.padding(bottom = 12.dp).padFocus(RoundedCornerShape(50)), onClick = { onChange { it.resetControls() } }) { Text("Reset To Default") }
                }
                Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg)) {
                    PadAction.entries.forEachIndexed { i, a ->
                        Row(
                            Modifier.fillMaxWidth().padFocus(CardShape).clickable { remapping = a }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(a.title, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            if (pad.isBound(a)) PadGlyph(pad.button(a), pad.style, 30.dp)
                            else Text("Not set", fontSize = 13.sp, color = Muted)
                        }
                        if (i < PadAction.entries.lastIndex) HorizontalDivider(color = Muted.copy(alpha = 0.15f))
                    }
                }
                remapping?.let { action ->
                    RemapDialog(
                        action, pad,
                        onPick = { b -> onChange { it.copy(controls = it.padMap().assign(action, b)) }; remapping = null },
                        onClear = { onChange { it.copy(controls = it.padMap().clear(action)) }; remapping = null },
                        onDismiss = { remapping = null },
                    )
                }
            }
            "haptics" -> SettingSheet("Vibration method", { sheet = null }) {
                // Try each way of making vibration and keep the one where 25% and 100% feel different.
                if (haptics != null) {
                    var method by remember { mutableStateOf(haptics.method) }
                    Text(haptics.capabilities(), fontSize = 12.sp, color = Muted)
                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        games.androidports.app.HapticMethod.entries.forEach { m ->
                            Pill(m.label, method == m, { method = m; haptics.method = m }, compact = true)
                        }
                    }
                    GroupLabel("Feel test", top = 6.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.25f, 0.5f, 0.75f, 1f).forEach { k ->
                            Pill("${(k * 100).toInt()}%", false, { haptics.sample(k, settings.vibrationTarget) }, compact = true)
                        }
                    }
                }
            }
        }
    }
}

/** A small label above a group of settings. */
@Composable
private fun GroupLabel(text: String, top: androidx.compose.ui.unit.Dp = 22.dp, color: Color? = null) {
    Text(
        text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = color ?: AccentSoft,
        modifier = Modifier.padding(start = 4.dp, top = top, bottom = 8.dp),
    )
}

/** A short note under a group. */
@Composable
private fun GroupNote(text: String) {
    Text(text, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp, top = 6.dp, end = 4.dp))
}

/** One card holding [rows] (nulls are skipped), with thin lines between them. */
@Composable
private fun Group(vararg rows: (@Composable () -> Unit)?, important: Boolean = false) {
    val shown = rows.filterNotNull()
    val amber = Color(0xFFFACC15)
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(CardBg)
            .then(
                if (important) Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(amber.copy(alpha = 0.16f), amber.copy(alpha = 0.05f))))
                    .border(1.5.dp, amber.copy(alpha = 0.55f), shape)
                else Modifier,
            ),
    ) {
        shown.forEachIndexed { i, row ->
            row()
            if (i < shown.lastIndex) HorizontalDivider(color = Muted.copy(alpha = 0.12f), modifier = Modifier.padding(horizontal = 14.dp))
        }
    }
}

/** A setting with a switch; the whole row toggles it. [note] is one short line (or none). */
@Composable
private fun ToggleRow(title: String, note: String?, checked: Boolean, brush: androidx.compose.ui.graphics.Brush? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padFocus(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = if (note == null) 12.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            note?.let { Text(it, fontSize = 12.sp, color = Muted) }
        }
        // The row takes the tap (and the controller selector); the switch only shows the state.
        if (brush != null) GradientSwitch(checked, onChange, Modifier.focusProperties { canFocus = false }, brush = brush)
        else Switch(checked = checked, onCheckedChange = null, modifier = Modifier.focusProperties { canFocus = false })
    }
}

/** A setting that shows its current value and opens something on tap. */
@Composable
private fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padFocus(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        Text("›", fontSize = 18.sp, color = Muted)
    }
}

/** A sheet from the bottom for one setting's choices (works with a controller: B or Back closes it). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SettingSheet(title: String, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val ap = LocalAp.current
    val backKey = games.androidports.app.LocalPadMap.current.button(PadAction.Back).key
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ap.sheetBg,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PopupStickNav()
        val first = remember { FocusRequester() }
        val padHere = LocalGamepadConnected.current
        if (padHere) LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
        FocusRingHost {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
                    .onPreviewKeyEvent { e ->
                        if (e.key == backKey || e.key == androidx.compose.ui.input.key.Key.Back) {
                            if (e.type == KeyEventType.KeyUp) onDismiss()
                            true
                        } else false
                    },
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(bottom = 12.dp))
                // Scrolls when it's taller than the screen (by touch, the D-pad moving down it, or the right stick).
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).focusRequester(first)) { content() }
                GradientButton("Done", onDismiss, Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title)
        content()
    }
}

@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(note, fontSize = 12.sp, color = Muted)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.padFocus(RoundedCornerShape(50)))
    }
}

/** The pages the app can open on, in the order the Launch Page menu lists them. */
private val LaunchPages = listOf(
    MainTab.Library to "Play", MainTab.Home to "Home", MainTab.Games to "Games", MainTab.Devices to "Devices",
    MainTab.Compat to "Compatibility", MainTab.Report to "Add Report", MainTab.User to "User",
)

/** "Launch Page": which page opens first. A small pill (in place of a switch) that drops down the pages, each with its dock icon. */
@Composable
private fun LaunchPageRow(current: String, onPick: (String) -> Unit) {
    val ap = LocalAp.current
    val pick = LaunchPages.firstOrNull { it.first.name == current } ?: LaunchPages.first()
    var open by remember { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "launchChevron")
    // The whole row takes the tap and the controller selector (the small pill alone was easy for the D-pad to skip).
    Row(
        Modifier.fillMaxWidth().padFocus(RoundedCornerShape(12.dp)).clickable { open = true },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Launch Page", fontWeight = FontWeight.SemiBold)
            Text("The page PORTAL opens on.", fontSize = 12.sp, color = Muted)
        }
        Box {
            val pill = RoundedCornerShape(50)
            Row(
                Modifier.clip(pill).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(pick.first.fillStart(), pick.first.fillEnd())))
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TabIcon(pick.first, androidx.compose.ui.graphics.Color.White, 16.dp)
                Text(pick.second, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White, maxLines = 1)
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, null, tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn },
                )
            }
            androidx.compose.material3.DropdownMenu(
                expanded = open, onDismissRequest = { open = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = ap.sheetBg,
                border = androidx.compose.foundation.BorderStroke(1.dp, ap.outline),
                shadowElevation = 12.dp,
            ) {
                PopupStickNav()
                val first = remember { androidx.compose.ui.focus.FocusRequester() }
                val padHere = LocalGamepadConnected.current
                if (padHere) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(90); runCatching { first.requestFocus() } }
                // B (or whichever button is Back) closes the menu in one press. It's caught here, inside the menu's own
                // window, on the press itself; left to Android it took a second press.
                val backKey = games.androidports.app.LocalPadMap.current.button(games.androidports.app.PadAction.Back).key
                FocusRingHost {
                    Column(
                        Modifier.padding(horizontal = 6.dp, vertical = 2.dp).width(196.dp)
                            .onPreviewKeyEvent { e ->
                                val k = e.key
                                if (k == backKey || k == androidx.compose.ui.input.key.Key.ButtonB || k == androidx.compose.ui.input.key.Key.Back || k == androidx.compose.ui.input.key.Key.Escape) {
                                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) open = false
                                    true
                                } else false
                            },
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        LaunchPages.forEachIndexed { i, (tab, label) ->
                            val on = tab == pick.first
                            val row = RoundedCornerShape(12.dp)
                            Row(
                                Modifier.fillMaxWidth().then(if (on || (i == 0 && LaunchPages.none { it.first == pick.first })) Modifier.focusRequester(first) else Modifier)
                                    .clip(row)
                                    .background(if (on) androidx.compose.ui.graphics.Brush.linearGradient(listOf(tab.fillStart().copy(alpha = 0.22f), tab.fillEnd().copy(alpha = 0.22f))) else androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Transparent))
                                    .padFocus(row).clickable { onPick(tab.name); open = false }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier.size(28.dp).clip(RoundedCornerShape(9.dp))
                                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(tab.fillStart(), tab.fillEnd()))),
                                    contentAlignment = Alignment.Center,
                                ) { TabIcon(tab, androidx.compose.ui.graphics.Color.White, 16.dp) }
                                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                                if (on) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, null, tint = AccentSoft, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padFocus(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text("›", fontSize = 18.sp, color = Muted)
    }
}

/** Pick the new button by pressing it on a controller, or by tapping it in the list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemapDialog(action: PadAction, pad: PadMap, onPick: (PadButton) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(action.title) },
        text = {
            Column(
                Modifier
                    .focusRequester(focus)
                    .focusable()
                    .onPreviewKeyEvent { e ->
                        // Y clears the binding; any other button becomes the new one.
                        if (e.key == androidx.compose.ui.input.key.Key.ButtonY) { if (e.type == KeyEventType.KeyDown) onClear(); return@onPreviewKeyEvent true }
                        val b = PadButton.entries.firstOrNull { it.key == e.key }
                        if (b != null) { if (e.type == KeyEventType.KeyDown) onPick(b); true } else false
                    },
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Press a button on your controller, or tap one.", fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PadGlyph(PadButton.Y, pad.style, 22.dp)
                    Text("Clear (no button)", fontSize = 13.sp, color = Muted, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClear).padding(vertical = 4.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PadButton.entries.forEach { b ->
                        val sel = pad.button(action) == b
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).border(2.dp, if (sel) AccentSoft else Color.Transparent, RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { onPick(b) }.padding(4.dp),
                        ) { PadGlyph(b, pad.style, 34.dp) }
                    }
                }
                Text("If another action already uses that button, the two swap.", fontSize = 12.sp, color = Muted)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A little screen, upright or sideways, with the dock drawn at its top or bottom edge. */
@Composable
private fun DockPicture(landscape: Boolean, bottom: Boolean, chosen: Boolean) {
    val ap = LocalAp.current
    val w = if (landscape) 44.dp else 26.dp
    val h = if (landscape) 26.dp else 42.dp
    androidx.compose.foundation.Canvas(Modifier.size(w, h)) {
        val r = 4.dp.toPx()
        drawRoundRect(ap.muted.copy(alpha = 0.5f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
        val barH = 4.dp.toPx()
        val inset = 4.dp.toPx()
        val y = if (bottom) size.height - inset - barH else inset
        drawRoundRect(
            if (chosen) ButtonBrush else androidx.compose.ui.graphics.SolidColor(ap.muted),
            topLeft = androidx.compose.ui.geometry.Offset(inset, y),
            size = androidx.compose.ui.geometry.Size(size.width - inset * 2, barH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barH / 2),
        )
    }
}

/**
 * Starts Portal fresh: a new task for the main screen, then this process ends, so everything held in memory (stuck
 * downloads, caches, a page in a bad state) starts over. Saved settings, favourites and downloaded files are kept.
 */
private fun restartApp(context: android.content.Context) {
    val app = context.applicationContext
    val launch = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
    val restart = android.content.Intent.makeRestartActivityTask(launch.component)
    // The system has the new screen queued; once this process is gone it starts a fresh one for it.
    app.startActivity(restart)
    Runtime.getRuntime().exit(0)
}

/**
 * Settings › Permissions: each permission with whether it's on. Off: Allow asks for it. On: Manage opens Android's own
 * page for it, where it can be switched off (apps can't revoke a permission themselves). Re-checked whenever the user
 * comes back to the app.
 */
@Composable
private fun PermissionSettings() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var notify by remember { mutableStateOf(games.androidports.app.PortUpdates.notificationsAllowed(context)) }
    var install by remember { mutableStateOf(games.androidports.app.ApkInstaller.canInstall(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        notify = games.androidports.app.PortUpdates.notificationsAllowed(context)
        install = games.androidports.app.ApkInstaller.canInstall(context)
        onPauseOrDispose { }
    }
    val openNotificationSettings = {
        val i = if (android.os.Build.VERSION.SDK_INT >= 26)
            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        else android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Unit
    }
    // Android stops showing its popup once notifications have been refused twice; the answer then comes back at once.
    // In that case Allow opens the notification settings page instead.
    val askedAt = remember { longArrayOf(0L) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        notify = ok || games.androidports.app.PortUpdates.notificationsAllowed(context)
        if (!ok && android.os.SystemClock.uptimeMillis() - askedAt[0] < 350) openNotificationSettings()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermissionSettingRow(
            "Allow Notifications", "Allows notifications for port updates and app releases to be enabled.", notify,
            onAllow = {
                // Android 13+ asks in a popup (until it's been refused twice; then only its settings page can turn it on).
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    askedAt[0] = android.os.SystemClock.uptimeMillis()
                    runCatching { ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                } else openNotificationSettings()
            },
            onManage = openNotificationSettings,
        )
        PermissionSettingRow(
            "Port Manager", "Install and update ports in PORTAL.", install,
            onAllow = { games.androidports.app.ApkInstaller.askPermission(context) },
            onManage = { games.androidports.app.ApkInstaller.askPermission(context) },
        )
        Text("Allow turns a permission on. Manage opens Android's settings for it, where it can be turned off.", fontSize = 12.sp, color = Muted)
    }
}

/**
 * Anonymous Statistics (Settings › Advanced): a switch (it's PORTAL's own choice, not an Android permission), on by
 * default. The whole row toggles it, so a controller can reach it like the other rows.
 */
@Composable
internal fun AnonymousStatsRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val on = games.androidports.app.Stats.enabled
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padFocus(RoundedCornerShape(12.dp))
            .clickable { games.androidports.app.Stats.set(context, !on) }
            // Spaced like the other rows of a settings card.
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Anonymous Statistics", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                "Shares which app each port installs as, so PORTAL can recognize installed ports for everyone. Nothing about you or your device is sent.",
                fontSize = 12.sp, color = Muted,
            )
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = null, modifier = Modifier.focusProperties { canFocus = false })
    }
}

@Composable
private fun PermissionSettingRow(title: String, detail: String, granted: Boolean, onAllow: () -> Unit, onManage: () -> Unit) {
    val pill = RoundedCornerShape(50)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    if (granted) "Allowed" else "Off", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = if (granted) Good else SiteAmber,
                    modifier = Modifier.clip(pill).background((if (granted) Good else SiteAmber).copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            Text(detail, fontSize = 12.sp, color = Muted)
        }
        if (granted) {
            Text(
                "Manage", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentSoft,
                modifier = Modifier.clip(pill).border(1.dp, LocalAp.current.outline, pill).padFocus(pill).clickable(onClick = onManage)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        } else {
            Text(
                "Allow", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(pill).background(ButtonBrush).padFocus(pill).clickable(onClick = onAllow)
                    .padding(horizontal = 18.dp, vertical = 7.dp),
            )
        }
    }
}


/** Screensaver timeout steps, in seconds (0 = never). */
private val SAVER_TIMEOUTS = listOf(0, 30, 60, 120, 300, 600, 900)

private fun saverTimeoutLabel(sec: Int) = when {
    sec <= 0 -> "Disabled"
    sec < 60 -> "${sec}s"
    else -> "${sec / 60}m"
}

/**
 * A slider that snaps to a few set values, with each value's name under its stop. Tap or drag to pick; with a
 * controller, left and right move it a stop at a time.
 */
@Composable
private fun TimeoutSlider(index: Int, labels: List<String>, onPick: (Int) -> Unit) {
    val ap = LocalAp.current
    val last = labels.lastIndex
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    val cur by androidx.compose.runtime.rememberUpdatedState(index)
    var widthPx by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    val pos by androidx.compose.animation.core.animateFloatAsState(index / last.toFloat(), androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 700f), label = "timeout")
    fun at(x: Float) {
        val i = Math.round((x / widthPx).coerceIn(0f, 1f) * last)
        if (i != cur) pick(i)
    }
    val shape = RoundedCornerShape(50)
    Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Box(
            Modifier.fillMaxWidth().height(32.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .padFocus(shape)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { if (cur > 0) pick(cur - 1); true }
                        androidx.compose.ui.input.key.Key.DirectionRight -> { if (cur < last) pick(cur + 1); true }
                        else -> false
                    }
                }
                .focusable()
                .pointerInput(Unit) { detectTapGestures { at(it.x) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> at(ch.position.x) } },
        ) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val pad = 10.dp.toPx()
                val w = size.width - pad * 2
                val y = size.height / 2f
                val track = 4.dp.toPx()
                drawLine(ap.tagBg, Offset(pad, y), Offset(pad + w, y), track, StrokeCap.Round)
                val x = pad + w * pos
                drawLine(Brush.horizontalGradient(listOf(Color(0xFFFF4FB0), Color(0xFFA64DF0))), Offset(pad, y), Offset(x, y), track, StrokeCap.Round)
                for (i in 0..last) drawCircle(if (i <= index) Color.White.copy(alpha = 0.8f) else ap.tagBg, 2.5.dp.toPx(), Offset(pad + w * i / last, y))
                drawCircle(Color.Black.copy(alpha = 0.25f), 10.dp.toPx(), Offset(x, y + 1.dp.toPx()))
                drawCircle(Color.White, 9.dp.toPx(), Offset(x, y))
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            labels.forEachIndexed { i, l ->
                Text(
                    l, fontSize = 11.sp,
                    fontWeight = if (i == index) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == index) ap.text else Muted,
                    modifier = Modifier.fillMaxWidth().wrapContentWidth(
                        androidx.compose.ui.BiasAlignment.Horizontal(-1f + 2f * i / last),
                    ),
                )
            }
        }
    }
}

/**
 * First row of Settings › App: PORTAL's version, with Up To Date or Update Available once the release check has run (nothing
 * extra before that, or when no release repo is set). Update Available downloads and installs it, like Home's badge.
 */
@Composable
private fun AppVersionRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { games.androidports.app.AppUpdate.checkIfStale(context) }
    val found = games.androidports.app.AppUpdate.available
    val states by games.androidports.app.ApkInstaller.states.collectAsState()
    val st = states[games.androidports.app.AppUpdate.ID]
    val pill = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth()
            .then(if (found != null) Modifier.padFocus(RoundedCornerShape(12.dp)).clickable { games.androidports.app.AppUpdate.start(context) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Version", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            val current = games.androidports.app.AppUpdate.currentVersion
            Text(
                if (found == null) current else current + " · " + when (st) {
                    is games.androidports.app.DownloadState.Running -> st.progress?.let { "Downloading ${found.version} · ${(it * 100).toInt()}%" } ?: "Downloading ${found.version}…"
                    is games.androidports.app.DownloadState.Ready -> "${found.version} is ready to install"
                    else -> "${found.version} is available"
                },
                fontSize = 12.sp, color = Muted,
            )
        }
        when {
            found != null -> Text(
                "Update Available", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1,
                modifier = Modifier.clip(pill).background(ButtonBrush).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            games.androidports.app.AppUpdate.checked -> Text(
                "Up To Date", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Good, maxLines = 1,
                modifier = Modifier.clip(pill).background(Good.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
