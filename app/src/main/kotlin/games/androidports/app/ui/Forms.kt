package games.androidports.app.ui

import games.androidports.app.ApkInstaller
import androidx.compose.ui.layout.layout

import androidx.compose.animation.core.animateFloat
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import games.androidports.app.DeviceProfile
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.SubmissionClient
import games.androidports.core.Catalog
import games.androidports.core.foldForSearch
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow

private enum class DeviceMode { Mine, Picked, Custom }

val RATINGS = listOf("Unplayable", "Poor", "Playable", "Good", "Great", "Perfect")
private val RAMS = listOf("2GB", "3GB", "4GB", "6GB", "8GB", "12GB", "16GB", "24GB")

/** A text field that suggests catalog entries as you type. Picking one sets [selectedId]; typing clears it. */
@Composable
private fun PickField(
    label: String,
    text: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    onText: (String) -> Unit,
    onPick: (String, String) -> Unit,
    enabled: Boolean = true,
) {
    Column {
        PadGatedField(Modifier.fillMaxWidth()) { gate ->
            OutlinedTextField(
                value = text,
                onValueChange = onText,
                enabled = enabled,
                label = { Text(label) },
                singleLine = true, keyboardOptions = DoneKeyboard,
                modifier = Modifier.fillMaxWidth().then(gate).dpadEscape(),
            )
        }
        if (enabled && selectedId == null && text.isNotBlank()) {
            val q = foldForSearch(text.trim())
            val matches = remember(text, options) { options.filter { q in foldForSearch(it.second) }.take(6) }
            if (matches.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { (id, name) -> Pill(name, false, { onPick(id, name) }) }
                }
            }
        }
    }
}

/** The Report tab: a full page for sending a compatibility report. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(
    catalog: Catalog,
    initialGameId: String?,
    device: DeviceProfile?,
    client: SubmissionClient,
    modifier: Modifier = Modifier,
    deviceGuess: games.androidports.core.Handheld? = null,
    onConfirmDevice: (games.androidports.core.Handheld) -> Unit = {},
    onRejectDevice: (games.androidports.core.Handheld) -> Unit = {},
    /** Installed ports (game id → package), to suggest the version being reported on. */
    installedPackages: Map<String, String> = emptyMap(),
) {
    val scope = rememberCoroutineScope()
    val games = remember(catalog) { catalog.games.filter { !it.flags.delisted }.map { it.id to it.name } }
    val devices = remember(catalog) { catalog.handhelds.map { it.id to it.name } }
    val processors = remember(catalog) {
        catalog.handhelds.flatMap { it.chipsets }.mapNotNull { c -> c.name?.let { c.id to it } }.distinctBy { it.first }
    }
    val startGame = initialGameId?.let(catalog::game)
    val known = device?.handheld

    var gameId by remember(initialGameId) { mutableStateOf(startGame?.id) }
    var gameText by remember(initialGameId) { mutableStateOf(startGame?.name ?: "") }
    var deviceId by remember { mutableStateOf(known?.id) }
    var deviceText by remember { mutableStateOf(device?.name ?: "") }
    var procId by remember { mutableStateOf(known?.chipsets?.firstOrNull()?.id) }
    var procText by remember { mutableStateOf(device?.processor ?: "") }
    var rating by remember { mutableStateOf<String?>(null) }
    var ram by remember { mutableStateOf(device?.ram?.takeIf { it in RAMS }) }
    var notes by remember { mutableStateOf("") }
    var portVersion by remember { mutableStateOf("") }
    var portVersionAuto by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var deviceMode by remember { mutableStateOf(if (device != null && device.name.isNotBlank()) DeviceMode.Mine else DeviceMode.Custom) }
    // Device detection finishes in the background; if it lands after this page opened (and nothing was typed yet), fill it in.
    LaunchedEffect(device) {
        if (device != null && device.name.isNotBlank() && deviceMode == DeviceMode.Custom && deviceText.isBlank()) {
            deviceMode = DeviceMode.Mine
            deviceText = device.name; deviceId = device.handheld?.id
            procId = device.handheld?.chipsets?.firstOrNull()?.id; procText = device.processor ?: ""
            ram = device.ram?.takeIf { it in RAMS }
        }
    }
    val deviceFocus = remember { FocusRequester() }
    var focusDeviceField by remember { mutableStateOf(0) }
    LaunchedEffect(focusDeviceField) {
        if (focusDeviceField > 0) { kotlinx.coroutines.delay(150); runCatching { deviceFocus.requestFocus() } }
    }
    val accent = SiteAmber

    val canSend = gameId != null && rating != null && deviceText.isNotBlank() && !sending

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = DockClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Title, compact like the Play page's (up in the top bar in landscape with the dock at the bottom). The pink at
        // the end of the gradient is pulled 20% back toward the amber.
        PageTitle(
            title = "Compatibility Report",
            subtitle = "Report how a game runs on your device",
            colors = listOf(accent, androidx.compose.ui.graphics.lerp(SitePink, accent, 0.2f)),
            tileColors = listOf(accent, SitePink),
            titleSize = 22.sp,
            icon = { sz -> ReportIcon(sz, Color.White) },
        )

        if (done) {
            Column(
                Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Report submitted!", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Good)
                Text("Thanks for sharing your findings, traveler.", fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
                GradientButton("Add another", {
                    done = false; rating = null; notes = ""; gameId = null; gameText = ""; portVersion = ""; portVersionAuto = true
                })
            }
        } else {
            FormCard("Game") {
                if (gameId != null) {
                    val g = catalog.game(gameId!!)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CoverImage(g, catalog.imageUrl(g?.cover), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.height(64.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)),
                        )
                        Text(g?.name ?: gameText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Pill("Change", false, { gameId = null; gameText = "" }, compact = true)
                    }
                } else {
                    SearchBar(gameText, { gameText = it; gameId = null }, "Search for a game", Modifier.fillMaxWidth())
                    if (gameText.isNotBlank()) {
                        val q = foldForSearch(gameText.trim())
                        val matches = remember(gameText, games) { games.filter { q in foldForSearch(it.second) }.take(6) }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            matches.forEach { (id, name) ->
                                val g = catalog.game(id)
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).clickable { gameId = id; gameText = name }.padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CoverImage(g, catalog.imageUrl(g?.cover), contentDescription = null, contentScale = ContentScale.Crop,
                                        modifier = Modifier.height(44.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp)).background(Color(0x33000000)),
                                    )
                                    Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                }
                            }
                            if (matches.isEmpty()) Text("No games match that search.", fontSize = 13.sp, color = Muted)
                        }
                    }
                }
            }

            FormCard("How does it run?") {
                RatingPicker(rating) { r -> rating = r }
            }

            FormCard("Your device") {
                deviceGuess?.let { h ->
                    DeviceConfirmCard(h, catalog.imageUrl(h.hero ?: h.images.firstOrNull()), onYes = {
                        onConfirmDevice(h)
                        deviceMode = DeviceMode.Picked
                        deviceId = h.id; deviceText = h.name
                        h.chipsets.firstOrNull()?.let { c -> procId = c.id; procText = c.name ?: "" }
                    }, onNo = { onRejectDevice(h) })
                }
                // Three ways in: this device (filled in and locked), a device from the list, or a custom one typed in.
                val useMine: () -> Unit = {
                    if (device != null) {
                        deviceMode = DeviceMode.Mine
                        deviceText = device.name; deviceId = known?.id
                        procId = known?.chipsets?.firstOrNull()?.id; procText = device.processor ?: ""
                        ram = device.ram?.takeIf { it in RAMS }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (device != null && device.name.isNotBlank()) Pill("Use My Device", deviceMode == DeviceMode.Mine, useMine)
                    Pill("Select Device", deviceMode == DeviceMode.Picked, { picking = true })
                    Pill("Custom Device", deviceMode == DeviceMode.Custom, {
                        // Clears the fields; the keyboard only comes up when the user taps a field.
                        deviceMode = DeviceMode.Custom
                        deviceId = null; deviceText = ""; procId = null; procText = ""; ram = null
                    })
                }
                val locked = deviceMode == DeviceMode.Mine
                PadGatedField(Modifier.fillMaxWidth()) { gate ->
                    OutlinedTextField(
                        value = deviceText,
                        onValueChange = { deviceText = it.take(120); deviceId = null; deviceMode = DeviceMode.Custom },
                        enabled = !locked,
                        label = { Text("Device") },
                        singleLine = true, keyboardOptions = DoneKeyboard,
                        modifier = Modifier.fillMaxWidth().then(gate).focusRequester(deviceFocus).dpadEscape(),
                    )
                }
                PickField("Processor (optional)", procText, procId, processors,
                    onText = { procText = it; procId = null },
                    onPick = { id, name -> procId = id; procText = name },
                    enabled = !locked)
                Text("RAM (optional)", fontSize = 13.sp, color = Muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val offered = when {
                        locked -> listOfNotNull(ram)
                        else -> deviceId?.let(catalog::handheld)?.ram?.map { it.replace(" ", "").uppercase() }?.takeIf { it.isNotEmpty() }
                    }
                    RAMS.forEach { r ->
                        // Sizes that don't apply (to your own device, or the picked one) are greyed out and can't be tapped.
                        val ok = !locked && (offered == null || r in offered)
                        val shownOk = ok || (locked && r == ram)
                        Pill(r, ram == r, { if (ok) ram = if (ram == r) null else r }, Modifier.alpha(if (shownOk) 1f else 0.3f), compact = true)
                    }
                }
            }

            // The version tested: suggested from what was last installed through the app (or the installed app's own
            // version), and editable.
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val suggestedVersion = remember(gameId, installedPackages) {
                gameId?.let { id ->
                    ApkInstaller.installedVersion(ctx, id)
                        ?: installedPackages[id]?.let { pkg -> runCatching { ctx.packageManager.getPackageInfo(pkg, 0).versionName }.getOrNull() }
                }.orEmpty()
            }
            androidx.compose.runtime.LaunchedEffect(suggestedVersion) { if (portVersion.isBlank() || portVersionAuto) { portVersion = suggestedVersion; portVersionAuto = true } }
            FormCard("Port version") {
                PadGatedField(Modifier.fillMaxWidth()) { gate ->
                    OutlinedTextField(
                        value = portVersion,
                        onValueChange = { portVersion = it.take(60); portVersionAuto = false },
                        label = { Text("Version you tested (optional)") },
                        supportingText = if (portVersionAuto && portVersion.isNotBlank()) { { Text("Suggested from your installed version") } } else null,
                        singleLine = true, keyboardOptions = DoneKeyboard,
                        modifier = Modifier.fillMaxWidth().then(gate).dpadEscape(),
                    )
                }
            }

            FormCard("Notes") {
                // With a controller: A starts typing (the keyboard doesn't pop up just from moving here), B puts it away.
                PadGatedField(Modifier.fillMaxWidth()) { gate ->
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it.take(1000) },
                        label = { Text("Settings, FPS, issues… (optional)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().then(gate).dpadEscape(),
                    )
                }
            }

            error?.let { Text(it, color = Pink, fontSize = 13.sp) }
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (canSend) ButtonBrush else Brush.linearGradient(listOf(Color(0x33808080), Color(0x33808080))))
                    .padFocus(RoundedCornerShape(12.dp)).clickable(enabled = canSend) {
                        sending = true; error = null
                        scope.launch {
                            client.sendReport(
                                gameId = gameId!!, gameName = gameText.trim(), rating = rating!!,
                                deviceId = deviceId, deviceName = deviceText.trim(),
                                processorId = procId, customProcessor = procText.trim(),
                                ram = ram, notes = notes.trim(), portVersion = portVersion.trim(),
                            ).onSuccess { done = true }.onFailure { error = it.message }
                            sending = false
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (sending) "Submitting…" else "Submit report", color = Color.White.copy(alpha = if (canSend) 1f else 0.6f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (!canSend && !sending) {
                Text("Pick a game and playability rating to submit report", fontSize = 12.sp, color = Muted)
            }
            // Keep clear of the system navigation bar.
            androidx.compose.foundation.layout.Spacer(Modifier.navigationBarsPadding().height(7.dp))
        }
        }
    if (picking) {
        var q by remember { mutableStateOf("") }
        var showOptions by remember { mutableStateOf(false) }
        var kind by remember { mutableStateOf<String?>(null) }
        var order by remember { mutableStateOf("A → Z") }
        val kinds = remember(catalog) { catalog.handhelds.mapNotNull { it.type?.takeIf { t -> t.isNotBlank() } }.distinct().sorted() }
        val list = remember(q, kind, order, catalog) {
            val f = foldForSearch(q.trim())
            val matched = catalog.handhelds.filter { h ->
                (f.isEmpty() || f in foldForSearch(listOfNotNull(h.name, h.company).joinToString(" "))) && (kind == null || h.type == kind)
            }
            when (order) {
                "Newest" -> matched.sortedByDescending { it.released ?: "" }
                "Performance" -> matched.sortedByDescending { it.performanceScore ?: -1.0 }
                else -> matched.sortedBy { it.name.lowercase() }
            }
        }
        androidx.compose.ui.window.Dialog(onDismissRequest = { picking = false }) {
        FocusRingHost {
            DialogBlurBehind(grain = false)
            Column(
                Modifier.fillMaxWidth().height(560.dp).clip(RoundedCornerShape(18.dp)).background(LocalAp.current.sheetBg).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Select Device", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchBar(q, { q = it }, "Search devices", Modifier.weight(1f))
                    IconPill(ApIcons.Tune, "Filter and sort", { showOptions = !showOptions }, badge = if (kind != null) 1 else 0, size = 42.dp)
                }
                androidx.compose.animation.AnimatedVisibility(showOptions) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("TYPE", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill("All", kind == null, { kind = null }, compact = true)
                            kinds.forEach { k -> Pill(k, kind == k, { kind = if (kind == k) null else k }, compact = true) }
                        }
                        Text("SORT", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("A → Z", "Newest", "Performance").forEach { o -> Pill(o, order == o, { order = o }, compact = true) }
                        }
                    }
                }
                androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.weight(1f)) {
                    if (list.isEmpty()) item { Text("No devices match.", color = Muted, fontSize = 13.sp) }
                    items(list.size) { idx ->
                        val h = list[idx]
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).padFocus(RoundedCornerShape(10.dp)).clickable {
                                deviceMode = DeviceMode.Picked
                                deviceId = h.id; deviceText = h.name
                                h.chipsets.firstOrNull()?.let { c -> procId = c.id; procText = c.name ?: "" }
                                val sizes = h.ram.map { it.replace(" ", "").uppercase() }
                                if (ram != null && sizes.isNotEmpty() && ram !in sizes) ram = null
                                if (sizes.size == 1) ram = sizes.first().takeIf { it in RAMS }
                                picking = false
                            }.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AsyncImage(
                                model = catalog.imageUrl(h.hero ?: h.images.firstOrNull()), contentDescription = null, contentScale = ContentScale.Fit,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).deviceBackdrop().padding(3.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(h.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(listOfNotNull(h.chipsets.firstOrNull()?.name, h.type).joinToString(" · "), fontSize = 12.sp, color = Muted)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        // Not in the list: clear the pick and jump to the device name field to type it in.
                        deviceMode = DeviceMode.Custom
                        deviceId = null; deviceText = ""; procId = null; procText = ""; ram = null
                        picking = false
                    }) { Text("Device Not Listed") }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    TextButton(onClick = { picking = false }) { Text("Cancel") }
                }
            }
                }
    }
    }
}

@Composable
private fun FormCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(CardShape).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AccentSoft)
        content()
    }
}

@Composable
fun SuggestPortDialog(
    client: SubmissionClient,
    onDismiss: () -> Unit,
    device: games.androidports.app.DeviceProfile? = null,
    catalog: games.androidports.core.Catalog? = null,
) {
    val ap = LocalAp.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    // Device tested on: this device, one from the list, or typed in (like the compatibility report).
    val mine = device?.name?.takeIf { it.isNotBlank() }
    var deviceMode by remember { mutableStateOf(if (mine != null) DeviceMode.Mine else DeviceMode.Custom) }
    var deviceText by remember { mutableStateOf(mine ?: "") }
    var pickingDevice by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    val canSend = name.isNotBlank() && link.isNotBlank() && confirmed && !sending
    val scroll = rememberScrollState()

    // A little wider than a standard dialog.
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!sending) onDismiss() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        FocusRingHost {
        // Blurred and dimmed, without the sandy grain.
        DialogBlurBehind(grain = false)
        Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(ap.sheetBg)) {
            // Header
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(SitePink.copy(alpha = 0.28f), SitePurple.copy(alpha = 0.22f))))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(ButtonBrush), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(ApIcons.Upload, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Column {
                    Text(if (done) "Thanks!" else "Submit a Port", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (done) "We'll review it for the index." else "A native Android port that isn't listed yet", fontSize = 12.sp, color = Muted)
                }
            }
            if (!done) {
                // The form scrolls; soft fades and a small chevron at the edges show there's more above or below.
                Box(Modifier.weight(1f, fill = false).heightIn(max = 420.dp)) {
                    Column(
                        Modifier.verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PadGatedField(Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp), ringInsetTop = 8.dp) { gate -> OutlinedTextField(name, { name = it.take(120) }, label = { Text("Game name") }, singleLine = true, keyboardOptions = DoneKeyboard, modifier = Modifier.fillMaxWidth().then(gate).dpadEscape()) }
                        PadGatedField(Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp), ringInsetTop = 8.dp) { gate -> OutlinedTextField(link, { link = it.take(300) }, label = { Text("Link to the port (GitHub, store page…)") }, singleLine = true, keyboardOptions = DoneKeyboard, modifier = Modifier.fillMaxWidth().then(gate).dpadEscape()) }
                        Text("Device you tested on (optional)", fontSize = 13.sp, color = Muted)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (mine != null) Pill("This Device", deviceMode == DeviceMode.Mine, { deviceMode = DeviceMode.Mine; deviceText = mine })
                            if (catalog != null) Pill("Select Device", deviceMode == DeviceMode.Picked, { pickingDevice = true })
                            Pill("Custom Device", deviceMode == DeviceMode.Custom, { deviceMode = DeviceMode.Custom; deviceText = "" })
                        }
                        PadGatedField(Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp), ringInsetTop = 8.dp) { gate ->
                            OutlinedTextField(
                                deviceText, { deviceText = it.take(200); deviceMode = DeviceMode.Custom },
                                enabled = deviceMode != DeviceMode.Mine,
                                label = { Text("Device") }, singleLine = true, keyboardOptions = DoneKeyboard, modifier = Modifier.fillMaxWidth().then(gate).dpadEscape(),
                            )
                        }
                        if (pickingDevice && catalog != null) {
                            DevicePickerDialog(catalog, null, onPick = { h ->
                                pickingDevice = false
                                if (h != null) { deviceMode = DeviceMode.Picked; deviceText = h.name }
                            }, onDismiss = { pickingDevice = false })
                        }
                        PadGatedField(Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp), ringInsetTop = 8.dp) { gate -> OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text("Notes (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth().then(gate).dpadEscape()) }
                        Row(
                            // No grey press/focus wash behind the line (the selector outline shows focus instead).
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padFocus(RoundedCornerShape(12.dp))
                                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { confirmed = !confirmed }
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = confirmed, onCheckedChange = null)
                            Text(" I solemnly swear that this is an Android port.", fontSize = 13.sp)
                        }
                        error?.let { Text(it, color = Pink, fontSize = 13.sp) }
                    }
                    val bg = ap.sheetBg
                    androidx.compose.animation.AnimatedVisibility(scroll.canScrollBackward, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                        Box(Modifier.fillMaxWidth().height(22.dp).background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f)))))
                    }
                    androidx.compose.animation.AnimatedVisibility(scroll.canScrollForward, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                        Box(
                            Modifier.fillMaxWidth().height(40.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg))),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val bob = androidx.compose.animation.core.rememberInfiniteTransition(label = "more")
                                .animateFloat(0f, 4f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "bob")
                            androidx.compose.material3.Icon(
                                ApIcons.ArrowDown, contentDescription = null, tint = AccentSoft,
                                modifier = Modifier.padding(bottom = 4.dp).size(20.dp).graphicsLayer { translationY = bob.value * density },
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (done) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    GradientButton("Close", onDismiss)
                } else {
                    TextButton(enabled = !sending, onClick = onDismiss) { Text("Cancel") }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.height(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (canSend) ButtonBrush else Brush.linearGradient(listOf(Color(0x33808080), Color(0x33808080))))
                            .padFocus(RoundedCornerShape(12.dp)).clickable(enabled = canSend) {
                                sending = true; error = null
                                scope.launch {
                                    client.sendSuggestion(name.trim(), link.trim(), deviceText.trim(), notes.trim())
                                        .onSuccess { done = true }.onFailure { error = it.message }
                                    sending = false
                                }
                            }
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (sending) "Sending…" else "Submit", color = Color.White.copy(alpha = if (canSend) 1f else 0.6f), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
            }
    }
}

/**
 * The rating as a heat track: one red-to-green bar with six stops from Unplayable to Perfect. Tap or drag along it (the
 * knob snaps to the nearest stop), or use the D-pad left/right. A bubble riding above the knob names the rating.
 */
@Composable
private fun RatingPicker(selected: String?, onPick: (String) -> Unit) {
    val ap = LocalAp.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val idx = selected?.let { RATINGS.indexOf(it) }?.takeIf { it >= 0 }
    val n = RATINGS.size
    val colors = RATINGS.map { ratingColor(it) }
    // Knob position as a fraction of the track; springs between stops with a little overshoot
    // (damping 0.645: about 7% past the stop, a quarter less than the old 0.6).
    // While a finger is down the knob sits right under it; on release it springs to the stop it was over.
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val target = ((idx ?: (n - 1) / 2) + 0.5f) / n
    val knobAnim = remember { androidx.compose.animation.core.Animatable(target) }
    androidx.compose.runtime.LaunchedEffect(target, dragFrac) {
        val d = dragFrac
        if (d != null) knobAnim.snapTo(d)
        else knobAnim.animateTo(target, androidx.compose.animation.core.spring(dampingRatio = 0.645f, stiffness = 500f))
    }
    val pos = dragFrac ?: knobAnim.value
    val knobAlpha by androidx.compose.animation.core.animateFloatAsState(if (idx != null) 1f else 0f, label = "heatKnobAlpha")
    val bubbleColor by androidx.compose.animation.animateColorAsState(idx?.let { colors[it] } ?: ap.tagBg, label = "heatBubble")
    var widthPx by remember { mutableStateOf(1f) }
    var bubbleW by remember { mutableStateOf(0f) }
    val haptics = games.androidports.app.LocalHaptics.current
    val currentSel by androidx.compose.runtime.rememberUpdatedState(selected)
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    fun pickAt(x: Float) {
        val i = (x / widthPx * n).toInt().coerceIn(0, n - 1)
        if (RATINGS[i] != currentSel) { pick(RATINGS[i]); haptics?.perform(games.androidports.app.Haptic.Tick) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(64.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .blocksPageSwipes()
                .padFocus(RoundedCornerShape(16.dp))
                .onPreviewKeyEvent { e ->
                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val cur = idx ?: ((n - 1) / 2 + if (e.key == androidx.compose.ui.input.key.Key.DirectionLeft) 1 else 0)
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { if (cur > 0) onPick(RATINGS[cur - 1]); true }
                        androidx.compose.ui.input.key.Key.DirectionRight -> { if (cur < n - 1 || idx == null) onPick(RATINGS[(cur + if (idx == null) 0 else 1).coerceAtMost(n - 1)]); true }
                        else -> false
                    }
                }
                .focusable()
                .pointerInput(Unit) {
                    detectTapGestures { o -> pickAt(o.x) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFrac = (o.x / widthPx).coerceIn(0f, 1f); pickAt(o.x) },
                        onDragEnd = { dragFrac = null },
                        onDragCancel = { dragFrac = null },
                    ) { change, _ ->
                        change.consume()
                        dragFrac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        pickAt(change.position.x)
                    }
                },
        ) {
            // The track.
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).fillMaxWidth().height(12.dp)
                    .clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(colors)),
            )
            // Knob.
            Box(
                Modifier.align(Alignment.BottomStart).padding(bottom = 5.dp)
                    .offset { androidx.compose.ui.unit.IntOffset((pos * widthPx - with(density) { 11.dp.toPx() }).toInt(), 0) }
                    .graphicsLayer { alpha = knobAlpha }
                    .size(22.dp)
                    .shadow(6.dp, RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .border(4.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50)),
            )
            // Bubble naming the rating, kept inside the track's ends.
            Text(
                selected ?: "Slide or tap to rate",
                fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                color = if (idx != null) Color(0xFF14101E) else ap.muted,
                modifier = Modifier.align(Alignment.TopStart)
                    .onSizeChanged { bubbleW = it.width.toFloat() }
                    .offset {
                        val center = if (idx != null) pos * widthPx else widthPx / 2f
                        val x = (center - bubbleW / 2f).coerceIn(0f, (widthPx - bubbleW).coerceAtLeast(0f))
                        androidx.compose.ui.unit.IntOffset(x.toInt(), 0)
                    }
                    .clip(RoundedCornerShape(50)).background(bubbleColor)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        // Stop names under the track; tapping one picks it too.
        Row(Modifier.fillMaxWidth()) {
            RATINGS.forEachIndexed { i, r ->
                Text(
                    r, fontSize = 9.5.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                    fontWeight = if (i == idx) FontWeight.Bold else FontWeight.Medium,
                    color = if (i == idx) colors[i] else Muted,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onPick(r) }.padding(vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * One-line fields show "Done" on the keyboard's action key. Without it the app asked for nothing in particular, and
 * some keyboards labelled that key "Execute".
 */
private val DoneKeyboard = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done)
