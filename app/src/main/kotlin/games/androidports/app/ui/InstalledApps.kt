package games.androidports.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import games.androidports.core.foldForSearch

data class InstalledApp(val label: String, val packageName: String)

/** Apps with a launcher icon, A–Z. Needs the MAIN/LAUNCHER <queries> entry in the manifest. */
fun Context.launchableApps(): List<InstalledApp> = appsFrom(launcherInfos())

/** The raw launcher entries: a single package-manager query, with no labels loaded (that's the slow part). */
@Suppress("DEPRECATION")
internal fun Context.launcherInfos(): List<ResolveInfo> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return if (Build.VERSION.SDK_INT >= 33) {
        packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        packageManager.queryIntentActivities(intent, 0)
    }
}

/**
 * A cheap "has this app changed?" mark: when its APK file was last written (an update or reinstall changes it). Used to
 * tell whether the installed apps differ from the last scan, and to know when a remembered name is still good.
 */
internal fun launchStamp(ri: ResolveInfo): Long =
    runCatching { java.io.File(ri.activityInfo.applicationInfo.sourceDir).lastModified() }.getOrDefault(0L)

// App names, remembered: loading one reads the app's resources, which for a few hundred apps is the bulk of a scan.
// Keyed by language too, so changing the phone's language gets fresh names.
private val labelCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

private fun Context.labelOf(ri: ResolveInfo): String {
    val key = resources.configuration.locales.toLanguageTags() + "|" + ri.activityInfo.packageName + "/" + ri.activityInfo.name
    val stamp = launchStamp(ri)
    labelCache[key]?.takeIf { it.first == stamp }?.let { return it.second }
    return ri.loadLabel(packageManager).toString().also { labelCache[key] = stamp to it }
}

internal fun Context.appsFrom(infos: List<ResolveInfo>): List<InstalledApp> =
    infos
        .map { InstalledApp(labelOf(it), it.activityInfo.packageName) }
        .filter { it.packageName != packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }

fun Context.appLabel(pkg: String): String? =
    runCatching { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() }.getOrNull()

/** Opens the app. False if it was uninstalled or has no launcher activity. */
fun Context.launchApp(pkg: String): Boolean {
    val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
    startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    // For the Library's Recently Played tab.
    games.androidports.app.LibraryStore.notePlayed(this, pkg)
    return true
}

/** Words that name the game, used to float likely matches to the top of the picker. */
private fun matchScore(label: String, gameName: String): Int {
    val l = foldForSearch(label)
    val words = foldForSearch(gameName).split(Regex("[^a-z0-9]+")).filter { it.length > 2 }
    if (words.isEmpty()) return 0
    return words.count { it in l }
}

/** "Already installed?" picker: choose the installed app that is this port (or none). */
@Composable
fun InstalledAppPicker(gameName: String, current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps = remember(gameName) {
        context.launchableApps().sortedWith(compareByDescending<InstalledApp> { matchScore(it.label, gameName) }.thenBy { it.label.lowercase() })
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) {
        val q = foldForSearch(query).trim()
        if (q.isEmpty()) apps else apps.filter { q in foldForSearch(it.label) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which app is $gameName?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pick the installed app so you can open it from here.", fontSize = 13.sp, color = Muted)
                SearchBar(query, { query = it }, "Search your apps", Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        Row(
                            Modifier.fillMaxWidth().padFocus(RoundedCornerShape(10.dp)).clickable { onPick(app.packageName) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val icon = remember(app.packageName) {
                                runCatching { context.packageManager.getApplicationIcon(app.packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                            }
                            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (app.packageName == current) Text("Selected", fontSize = 12.sp, color = Good)
                        }
                    }
                }
            }
        },
        confirmButton = { if (current != null) TextButton(onClick = { onPick(null) }) { Text("Not Installed") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Play tab › Add Games: the user's own apps, each ticked when it's on their Play tab. Tap one to add or remove it.
 * Apps already on the Play tab as a recognised port aren't listed (they're there already).
 */
@Composable
fun AddGamesPicker(added: List<String>, linked: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps = remember { context.launchableApps().filter { it.packageName !in linked } }
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) {
        val q = foldForSearch(query).trim()
        if (q.isEmpty()) apps else apps.filter { q in foldForSearch(it.label) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Games") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pick any of your apps to show it on your Play tab.", fontSize = 13.sp, color = Muted)
                SearchBar(query, { query = it }, "Search your apps", Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        val on = app.packageName in added
                        Row(
                            Modifier.fillMaxWidth().padFocus(RoundedCornerShape(10.dp)).clickable { onToggle(app.packageName) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val icon = remember(app.packageName) {
                                runCatching { context.packageManager.getApplicationIcon(app.packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                            }
                            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(if (on) "✓ Added" else "Add", fontSize = 12.sp, color = if (on) Good else AccentSoft)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
