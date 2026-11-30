package games.androidports.app.ui

import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.GameFiles
import games.androidports.core.FileCheck
import games.androidports.core.Game
import games.androidports.core.MatchState
import games.androidports.core.readyToPlay
import games.androidports.core.filesRecipe
import games.androidports.core.needsGameFiles

/**
 * Game files wizard on a game page. Once the player has picked their game files folder (one time, for every game),
 * this finds the right file for each thing the port needs, checks the version where the port publishes a
 * fingerprint, and then either hands it over (copy into the port's folder, or send it straight to the port) or says
 * exactly which file to pick in the port's own picker.
 */
@Composable
fun GameFilesCard(game: Game, installedPackage: String?) {
    // Every port that runs from the player's own copy of the game: the approved recipe when it has one, otherwise one
    // made from its game files system (a file or folder named after the game).
    if (!game.needsGameFiles()) return
    val recipe = remember(game) { game.filesRecipe() }
    val context = LocalContext.current
    val ap = LocalAp.current
    LaunchedEffect(Unit) { GameFiles.rescanIfStale(context) }
    val tree = remember(GameFiles.folderName) { GameFiles.treeUri(context) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) GameFiles.setFolder(context, uri)
    }
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) GameFiles.addFolder(context, uri)
    }
    var checks by remember(game.id) { mutableStateOf<List<FileCheck>?>(null) }
    var checking by remember { mutableStateOf(false) }
    // Bumped by "Check fingerprint": runs the check again, now reading that big file in full.
    var recheck by remember { mutableStateOf(0) }
    var fingerprinting by remember { mutableStateOf(false) }
    val index = GameFiles.index
    LaunchedEffect(index, recipe, recheck) {
        if (tree == null || index.isEmpty()) { checks = null; return@LaunchedEffect }
        checking = true
        checks = runCatching { GameFiles.check(context, recipe, game.name) }.getOrNull()
        checking = false
        fingerprinting = false
    }
    val ready = checks?.readyToPlay() == true
    val prefs = remember { context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE) }
    var folded by remember { mutableStateOf(prefs.getBoolean("gamefiles_compact", false)) }
    val accent = if (ready) SiteGreen else SiteAmber

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The header folds the card to just this line; the choice is remembered for every game.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padFocus(RoundedCornerShape(12.dp)).clickable {
                folded = !folded
                prefs.edit().putBoolean("gamefiles_compact", folded).apply()
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.9f), accent.copy(alpha = 0.55f)))),
                contentAlignment = Alignment.Center,
            ) { Text(if (ready) "✓" else "▤", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp) }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("GAME FILES", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft)
                    // The wizard is still being built out (recipes and fingerprints are being filled in).
                    Text(
                        "WORK IN PROGRESS", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, color = SiteAmber, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(SiteAmber.copy(alpha = 0.14f))
                            .border(1.dp, SiteAmber.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                Text(
                    when {
                        tree == null -> "Find your files automatically"
                        fingerprinting -> "Checking the fingerprint…"
                        GameFiles.scanning || checking -> "Looking through your folder…"
                        ready -> "You should have everything this port needs"
                        else -> "Some files are missing"
                    },
                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                )
            }
            val turn by androidx.compose.animation.core.animateFloatAsState(if (folded) 0f else 180f, label = "filesChevron")
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = if (folded) "Show game files" else "Hide game files",
                tint = Muted, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn },
            )
        }

        AnimatedVisibility(!folded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (tree == null) {
            Text(
                "Choose the folder where you keep your game dumps once. Portal then finds the right file for every port, " +
                    "checks the version when it can, and helps you hand it over. Your files never leave your phone.",
                fontSize = 13.sp, color = Muted,
            )
            WizardButton("Choose my game files folder", SiteGreen) { pickFolder.launch(null) }
        }

        // What the port needs, and what we found.
        recipe.files.forEach { need ->
            val c = checks?.firstOrNull { it.need.id == need.id }
            FileRow(
                need.label, need.optional, c, scanning = tree != null && (checks == null || checking),
                onFingerprint = c?.takeIf { it.canFingerprint && !checking }?.file?.let { f ->
                    { GameFiles.allowFingerprint(f); fingerprinting = true; recheck++ }
                },
            )
        }

        if (GameFiles.scanning || checking) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)))

        // Hand-over.
        // Not installed yet: no hand-over (that needs the port), just what happens next.
        if (tree != null && checks != null && !GameFiles.scanning && !checking) {
            if (installedPackage == null) PreInstallNote(ready, if (recipe.files.size == 1) "this file" else "these files")
            else DeliveryBlock(game, recipe, checks!!, installedPackage)
        }

        // The port's own steps, folded away.
        var showSteps by remember(game.id) { mutableStateOf(false) }
        if (recipe.steps.isNotEmpty()) {
            // A full-width row (not a small link), so the controller's highlight can't skip past it.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ap.tagBg)
                    .padFocus(RoundedCornerShape(10.dp)).clickable { showSteps = !showSteps }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (showSteps) "Hide setup steps" else "Setup steps (${recipe.steps.size})",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft, modifier = Modifier.weight(1f),
                )
                val turn by androidx.compose.animation.core.animateFloatAsState(if (showSteps) 180f else 0f, label = "stepsChevron")
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = null,
                    tint = AccentSoft, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                )
            }
            AnimatedVisibility(showSteps) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recipe.steps.forEachIndexed { i, s ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                                modifier = Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(ButtonBrush).padding(top = 1.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Text(s, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                    recipe.requirements.takeIf { it.isNotEmpty() }?.let { Text("Needs: " + it.joinToString(" · "), fontSize = 12.sp, color = Muted) }
                    recipe.notes?.let { Text(it, fontSize = 12.sp, color = Muted) }
                }
            }
        }

        if (tree != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (GameFiles.folderCount > 1) "Folders: " else "Folder: ") + "${GameFiles.folderName ?: "chosen"} · ${GameFiles.index.count { !it.isDir }} files",
                    fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                SmallLink("Rescan") { GameFiles.rescan(context) }
                SmallLink("Change") { pickFolder.launch(null) }
                SmallLink("Add") { addFolder.launch(null) }
            }
        }
        Text("Portal never downloads games. It only uses files you already own.", fontSize = 10.sp, color = ap.muted.copy(alpha = 0.7f))
        }
        }
    }
}

/** Before the port is installed: a heads-up that files are still needed (nothing when they're all there). */
@Composable
private fun PreInstallNote(ready: Boolean, what: String) {
    if (ready) return
    val tone = Color(0xFFFB923C)
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(tone.copy(alpha = 0.10f)).border(1.dp, tone.copy(alpha = 0.3f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("!", color = tone, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(
            "You'll need $what from your own copy of the game before the port can run. You can still install it now.",
            fontSize = 13.sp, modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FileRow(label: String, optional: Boolean, c: FileCheck?, scanning: Boolean, onFingerprint: (() -> Unit)? = null) {
    val (chip, color) = when (c?.state) {
        MatchState.Verified -> "Verified" to SiteGreen
        MatchState.Likely -> "Found" to SiteGreen
        MatchState.Found -> "Found · version not checked" to Color(0xFF86EFAC)
        MatchState.WrongVersion -> "Wrong version" to Color(0xFFF87171)
        MatchState.WrongGame -> "Different game" to Color(0xFFF87171)
        MatchState.Unconfirmed -> "Not confirmed yet" to SiteAmber
        MatchState.Missing -> (if (optional) "Not found (optional)" else "Not found") to (if (optional) Muted else Color(0xFFFB923C))
        null -> (if (scanning) "Checking…" else "—") to Muted
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TagBg).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label + if (optional) " (optional)" else "", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            c?.file?.let { Text(it.path, fontSize = 11.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            c?.detail?.let { Text(it, fontSize = 11.sp, color = color) }
            // A big disc image isn't fingerprinted by itself (it takes a few minutes): the player starts it.
            if (onFingerprint != null) {
                val size = c?.file?.size ?: 0L
                Text(
                    "Check fingerprint" + if (size > 0) " (${"%.1f".format(size / 1_073_741_824.0)} GB, takes a few minutes)" else "",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSoft,
                    modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
                        .clickable(onClick = onFingerprint).padding(vertical = 2.dp),
                )
            }
        }
        Text(
            chip, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF14101E), maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun DeliveryBlock(game: Game, recipe: games.androidports.core.GameFilesRecipe, checks: List<FileCheck>, installedPackage: String?) {
    val d = recipe.delivery
    val context = LocalContext.current
    // Only files the wizard is sure of (a fingerprint still to check, or one that can't be, doesn't count).
    val found = checks.filter { it.file != null && it.state != MatchState.WrongVersion && it.state != MatchState.WrongGame && it.state != MatchState.Unconfirmed }
    if (found.isEmpty()) return
    when (d.mode) {
        "folder" -> {
            val path = d.path ?: return
            val target = GameFiles.targetTree(context, path)
            val grant = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) GameFiles.setTargetTree(context, path, uri)
            }
            Text(
                if (d.openAppFirst) "Open the port once so it creates Internal storage/$path, then copy your files there:"
                else "This port reads its files from Internal storage/$path.",
                fontSize = 13.sp, color = Muted,
            )
            found.forEach { c ->
                val key = "${game.id}/${c.need.id}"
                val p = GameFiles.copies[key]
                when {
                    p == 1f -> Text("✓ Copied ${c.file!!.name} to $path", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SiteGreen)
                    p != null && p >= 0f -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Copying ${c.file!!.name}… ${(p * 100).toInt()}%", fontSize = 13.sp)
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)))
                    }
                    else -> WizardButton(
                        if (target == null) "Allow access to $path" else "Copy ${c.file!!.name} to $path" + if (p == -1f) " (try again)" else "",
                        SiteGreen,
                    ) {
                        if (target == null) grant.launch(GameFiles.initialUriFor(path))
                        else GameFiles.copyInto(context, c.file!!, target, d.fileName ?: c.file!!.name, key)
                    }
                }
            }
        }
        "open_with" -> {
            val c = found.first()
            if (installedPackage == null) {
                Text("Install the port first, then come back here to send it your file.", fontSize = 13.sp, color = Muted)
            } else {
                var sent by remember { mutableStateOf<Boolean?>(null) }
                WizardButton(if (sent == true) "✓ Sent to the port" else "Send ${c.file!!.name} to the port", SiteGreen) {
                    sent = GameFiles.sendTo(context, c.file!!, installedPackage)
                }
                if (sent == false) Text("The port didn't accept it. Open the port and choose the file from its own menu instead.", fontSize = 12.sp, color = Color(0xFFF87171))
            }
        }
        "app_data" -> {
            val c = found.first()
            val where = listOfNotNull("Android/data", d.`package`, d.path).joinToString("/")
            Text(
                "Android doesn't let other apps put files here, so this one is a quick manual copy: copy ${c.file!!.name}" +
                    (d.fileName?.let { " as $it" } ?: "") + " into $where with your file manager or a PC.",
                fontSize = 13.sp,
            )
        }
        "computer" -> {
            Text("This port needs one step on a computer before your phone can use the files.", fontSize = 13.sp)
            d.guide?.let { url -> WizardButton("Open the guide", SiteBlue) { context.openUrl(url) } }
        }
        else -> { // picker
            Text(
                "In the port" + (d.button?.let { ", tap “$it” and" } ?: ",") + " choose " + (if (found.size == 1) "this file:" else "these:"),
                fontSize = 13.sp,
            )
            found.forEach { c ->
                Text(
                    c.file!!.path, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SiteGreen,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(SiteGreen.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            if (d.keepInPlace) Text("Keep it where it is: the port reads it from there.", fontSize = 12.sp, color = Muted)
            if (installedPackage != null) WizardButton("Launch game", SiteGreen) { context.launchApp(installedPackage) }
        }
    }
}

@Composable
private fun WizardButton(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.75f))))
            .padFocus(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp)) }
}

@Composable
private fun SmallLink(text: String, onClick: () -> Unit) {
    Text(
        text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentSoft,
        modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
