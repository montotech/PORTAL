package games.androidports.app.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import games.androidports.app.ApkInstaller
import games.androidports.app.DownloadState
import games.androidports.core.Catalog

private val DlGreen = Color(0xFF22C55E)

/** What a download is doing, in a few words. */
internal fun downloadStatus(st: DownloadState): String = when (st) {
    is DownloadState.Running -> st.progress?.let { "Downloading · ${(it * 100).toInt()}%" } ?: "Downloading…"
    is DownloadState.Paused -> "Paused" + (st.progress?.let { " · ${(it * 100).toInt()}%" } ?: "")
    is DownloadState.Ready -> "Ready to install"
    is DownloadState.Kept -> "Installed · APK kept"
    is DownloadState.Failed -> st.message
}

/**
 * One download: the port's cover, its name and status, a progress bar while it's coming in, and its actions (Pause /
 * Resume, Install, Retry, Cancel / Delete). Used in the top bar's pop-out and on the Download Manager page.
 */
@Composable
internal fun DownloadRow(
    gameId: String, st: DownloadState, catalog: Catalog?, modifier: Modifier = Modifier,
    /** Set on the first row of the top bar's pop-out, so a controller starts there. */
    coverFocus: androidx.compose.ui.focus.FocusRequester? = null,
    /** Tapping the cover (or A on it) opens the game's page. */
    onOpenGame: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val ap = LocalAp.current
    val pill = RoundedCornerShape(50)
    val game = catalog?.game(gameId)
    val name = ApkInstaller.names[gameId] ?: game?.name ?: "Port"
    /** Round icon button (pause, cancel). */
    @Composable
    fun iconAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
        Box(
            Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).border(1.dp, ap.outline, androidx.compose.foundation.shape.CircleShape)
                .padFocus(androidx.compose.foundation.shape.CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { androidx.compose.material3.Icon(icon, contentDescription = label, tint = AccentSoft, modifier = Modifier.size(16.dp)) }
    }
    @Composable
    fun action(label: String, primary: Boolean = false, onClick: () -> Unit) {
        Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (primary) Color.White else AccentSoft, maxLines = 1,
            modifier = Modifier.clip(pill)
                .then(if (primary) Modifier.background(ButtonBrush) else Modifier.border(1.dp, ap.outline, pill))
                .padFocus(pill).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ap.tagBg).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val coverShape = RoundedCornerShape(6.dp)
        Box(
            Modifier.width(34.dp).aspectRatio(3f / 4f)
                .then(if (coverFocus != null) Modifier.focusRequester(coverFocus) else Modifier)
                .clip(coverShape).background(Color(0x22000000))
                .then(if (onOpenGame != null && game != null) Modifier.padFocus(coverShape).clickable { onOpenGame(gameId) } else Modifier),
        ) {
            CoverImage(game, catalog?.imageUrl(game?.cover), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                downloadStatus(st), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = when (st) { is DownloadState.Failed -> Color(0xFFF87171); is DownloadState.Ready -> DlGreen; else -> ap.muted },
            )
            val p = when (st) {
                is DownloadState.Running -> st.progress ?: 0f
                is DownloadState.Paused -> st.progress ?: 0f
                else -> null
            }
            if (p != null) {
                // A slim bar in the app's gradient (grey while paused).
                Box(Modifier.fillMaxWidth().height(4.dp).clip(pill).background(ap.muted.copy(alpha = 0.2f))) {
                    Box(
                        Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)).height(4.dp).clip(pill)
                            .background(if (st is DownloadState.Paused) Brush.horizontalGradient(listOf(ap.muted, ap.muted)) else ButtonBrush),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            when (st) {
                is DownloadState.Running -> {
                    iconAction(PauseIcon, "Pause") { ApkInstaller.pause(gameId) }
                    iconAction(androidx.compose.material.icons.Icons.Filled.Close, "Cancel") { ApkInstaller.cancel(gameId, context) }
                }
                is DownloadState.Paused -> {
                    action("Resume", primary = true) { ApkInstaller.resume(context, gameId) }
                    iconAction(androidx.compose.material.icons.Icons.Filled.Close, "Cancel") { ApkInstaller.cancel(gameId, context) }
                }
                is DownloadState.Ready, is DownloadState.Kept -> {
                    val file = (st as? DownloadState.Ready)?.fileName ?: (st as DownloadState.Kept).fileName
                    action("Install", primary = true) { if (!ApkInstaller.installAgain(context, file)) ApkInstaller.cancel(gameId) }
                    action("Delete") { ApkInstaller.cancel(gameId, context) }
                }
                is DownloadState.Failed -> {
                    action("Retry", primary = true) { ApkInstaller.resume(context, gameId) }
                    action("Clear") { ApkInstaller.cancel(gameId, context) }
                }
            }
        }
    }
}

/** The full Download Manager page: every download, where downloads are saved, and whether APKs are kept. */
@Composable
fun DownloadsScreen(catalog: Catalog?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ap = LocalAp.current
    val states by ApkInstaller.states.collectAsState()
    var saveTo by remember { mutableStateOf(ApkInstaller.saveTo(context)) }
    var autoDelete by remember { mutableStateOf(ApkInstaller.autoDelete(context)) }
    var needsPermission by remember { mutableStateOf(ApkInstaller.needsStoragePermission(context)) }
    val askStorage = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        needsPermission = ApkInstaller.needsStoragePermission(context)
    }
    val sd = remember { ApkInstaller.sdCardDir(context) }
    var customLabel by remember { mutableStateOf(ApkInstaller.customLabel(context)) }
    // Android's folder picker: any folder on the phone or an SD card.
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ApkInstaller.setCustomTree(context, uri)
            customLabel = ApkInstaller.customLabel(context)
            saveTo = ApkInstaller.SaveTo.Custom
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).padding(bottom = DockClearance),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PageTitle(
            title = "Downloads",
            subtitle = "Ports downloading or waiting to install",
            colors = listOf(DlGreen, SiteCyan, Color(0xFF7A8CFF)),
            tileColors = listOf(DlGreen, Color(0xFF0EA5E9), SitePurple),
            icon = { sz -> Icon(ApIcons.Download, null, tint = Color.White, modifier = Modifier.size(sz)) },
        )

        // Downloads
        if (states.isEmpty()) {
            Text("Nothing downloading. Ports you install from their page show up here.", fontSize = 13.sp, color = ap.muted)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                states.entries.forEach { (id, st) -> DownloadRow(id, st, catalog) }
            }
        }

        // Files already in the download location (earlier downloads, or APKs put there by hand): install or delete.
        var stored by remember { mutableStateOf<List<ApkInstaller.StoredApk>>(emptyList()) }
        var storedTick by remember { mutableStateOf(0) }
        androidx.compose.runtime.LaunchedEffect(saveTo, customLabel, states.size, storedTick) {
            stored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { ApkInstaller.storedApks(context) }.getOrDefault(emptyList()) }
        }
        if (stored.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("In Your Download Folder")
            stored.forEach { f ->
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(ap.tagBg).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val date = remember(f.modified) { if (f.modified > 0) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(f.modified)) else null }
                        Text(listOfNotNull(games.androidports.app.formatBytes(f.bytes).takeIf { f.bytes > 0 }, date).joinToString(" · "), fontSize = 12.sp, color = ap.muted)
                    }
                    Text(
                        "Install", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).padFocus(RoundedCornerShape(50))
                            .clickable {
                                if (ApkInstaller.canInstall(context)) ApkInstaller.installStored(context, f) else ApkInstaller.askPermission(context)
                            }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                    Text(
                        "Delete", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ap.muted,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, ap.outline, RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
                            .clickable { ApkInstaller.deleteStored(context, f); storedTick++ }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Where downloads go
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Download Location")
            @Composable
            fun place(opt: ApkInstaller.SaveTo, detail: String, enabled: Boolean, onPick: (() -> Unit)? = null) {
                val chosen = saveTo == opt
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(if (chosen) Brush.linearGradient(listOf(SitePink.copy(alpha = 0.18f), SitePurple.copy(alpha = 0.16f))) else Brush.linearGradient(listOf(ap.tagBg, ap.tagBg)))
                        .border(if (chosen) 1.5.dp else 1.dp, if (chosen) ButtonBrush else Brush.linearGradient(listOf(ap.outline, ap.outline)), shape)
                        .padFocus(shape).clickable(enabled = enabled) { if (onPick != null) onPick() else { saveTo = opt; ApkInstaller.setSaveTo(context, opt) } }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Radio dot.
                    Box(
                        Modifier.size(18.dp).clip(RoundedCornerShape(50)).border(2.dp, if (chosen) AccentSoft else ap.muted, RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center,
                    ) { if (chosen) Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(ButtonBrush)) }
                    Column(Modifier.weight(1f)) {
                        Text(opt.label, fontWeight = FontWeight.SemiBold, color = if (enabled) ap.text else ap.muted)
                        Text(detail, fontSize = 12.sp, color = ap.muted)
                    }
                }
            }
            place(ApkInstaller.SaveTo.Internal, "Downloads/PORTAL on this device", true)
            place(ApkInstaller.SaveTo.External, if (sd != null) "PORTAL's folder on your SD card" else "No SD card found", sd != null)
            // Any folder: the first tap opens the picker; once one is picked, tapping again uses it (Change picks another).
            place(
                ApkInstaller.SaveTo.Custom,
                customLabel ?: "Pick any folder on this device or an SD card",
                true,
                onPick = if (customLabel == null) ({ pickFolder.launch(null) }) else null,
            )
            if (customLabel != null) {
                Text(
                    "Change folder", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSoft,
                    modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50))
                        .clickable { pickFolder.launch(null) }.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            if (saveTo == ApkInstaller.SaveTo.Internal && needsPermission) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This Android version needs storage access to save to Downloads. Until then, downloads stay in PORTAL's own space.", fontSize = 12.sp, color = ap.muted, modifier = Modifier.weight(1f))
                    Text(
                        "Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).padFocus(RoundedCornerShape(50))
                            .clickable { askStorage.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            if (saveTo == ApkInstaller.SaveTo.External && sd == null) {
                Text("No SD card found, so downloads stay in PORTAL's own space for now.", fontSize = 12.sp, color = ap.muted)
            }
        }

        // Keep or delete
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("After Installing")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ap.tagBg).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-delete after install", fontWeight = FontWeight.SemiBold)
                    Text("Removes the APK file once the port is installed.", fontSize = 12.sp, color = ap.muted)
                }
                GradientSwitch(autoDelete, { v -> autoDelete = v; ApkInstaller.setAutoDelete(context, v) }, brush = ButtonBrush)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Two bars: pause. (Material's core icon set has no pause icon.) */
internal val PauseIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M6,5h4v14H6z M14,5h4v14h-4z").toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.White),
        )
    }.build()
}
