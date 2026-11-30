package games.androidports.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import games.androidports.core.Game
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.TimeUnit

/** Where one in-app download is at. [progress] is 0..1, or null while the size is unknown. */
sealed interface DownloadState {
    data class Running(val fileName: String, val progress: Float?) : DownloadState
    data class Ready(val fileName: String) : DownloadState
    data class Failed(val message: String) : DownloadState
    /** Stopped by the user part-way; [resume][ApkInstaller.resume] carries on from where it got to. */
    data class Paused(val fileName: String, val progress: Float?) : DownloadState
    /** Installed, with its APK kept on the device because auto-delete is off. */
    data class Kept(val fileName: String) : DownloadState
}

/**
 * Downloads a port's APK inside the app and hands it to Android's installer. Downloads keep going if the user leaves
 * the game page. Nothing installs without the user confirming in the system installer.
 */
object ApkInstaller {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = Http.with(15, 60)
    private val noRedirects = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    /**
     * The app each game is linked to on this device (game id → package), kept up to date by the app. A download for a
     * game whose app is installed must be that same app, so a wrong or tampered file can't arrive as an "update".
     */
    @Volatile var linkedPackages: Map<String, String> = emptyMap()

    /** Port APKs only come from GitHub release downloads, over HTTPS. */
    private fun trustedHost(url: okhttp3.HttpUrl?): Boolean {
        if (url == null || !url.isHttps) return false
        val h = url.host.lowercase()
        return h == "github.com" || h.endsWith(".github.com") || h.endsWith(".githubusercontent.com")
    }
    /** What each download is fetching, so a paused one can pick up again. */
    private val pending = java.util.concurrent.ConcurrentHashMap<String, Pair<Game, ApkAsset>>()

    private fun prefs(c: Context) = c.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    /** Delete each APK once its port is installed (on by default). Off keeps the file, listed in the download manager. */
    fun autoDelete(context: Context): Boolean = prefs(context).getBoolean("auto_delete", true)

    fun setAutoDelete(context: Context, on: Boolean) { prefs(context).edit().putBoolean("auto_delete", on).apply() }

    /**
     * Where new downloads are saved. Internal storage (the default) is the phone's Downloads folder, in a PORTAL folder;
     * External storage is an SD card (PORTAL's folder on it). If the chosen place can't be used, downloads go to the
     * app's own space instead.
     */
    enum class SaveTo(val label: String) { Internal("Internal storage"), External("External storage"), Custom("Choose a folder") }

    /** The folder the user picked for [SaveTo.Custom] (Android's folder picker grants access to it for good). */
    fun customTree(context: Context): Uri? = prefs(context).getString("custom_tree", null)?.let(Uri::parse)

    fun setCustomTree(context: Context, tree: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        prefs(context).edit().putString("custom_tree", tree.toString()).apply()
        setSaveTo(context, SaveTo.Custom)
    }

    /** The picked folder as a readable path, e.g. "Internal storage/Download/Ports" or "SD card/APKs". */
    fun customLabel(context: Context): String? = customTree(context)?.let { t ->
        runCatching {
            val id = android.provider.DocumentsContract.getTreeDocumentId(t)
            val vol = id.substringBefore(':')
            val path = id.substringAfter(':', "")
            (if (vol.equals("primary", true)) "Internal storage" else "SD card") + if (path.isNotBlank()) "/$path" else ""
        }.getOrNull()
    }

    private fun treeParent(tree: Uri): Uri =
        android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))

    /** A file with this name in the picked folder, if there is one. */
    private fun findInTree(context: Context, name: String): Uri? {
        val tree = customTree(context) ?: return null
        return runCatching {
            val kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
            context.contentResolver.query(kids, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                var found: Uri? = null
                while (c.moveToNext()) if (c.getString(1) == name) { found = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)); break }
                found
            }
        }.getOrNull()
    }

    /** An APK lying in the download location (downloaded earlier, or put there by hand). */
    class StoredApk(val name: String, val bytes: Long, val modified: Long, val file: File? = null, val uri: Uri? = null)

    /**
     * Every APK (and .apk.zip) in the chosen download location, newest first. Unfinished downloads (.part) are left out;
     * they show as downloads instead.
     */
    fun storedApks(context: Context): List<StoredApk> {
        fun isApk(n: String) = n.endsWith(".apk", true) || n.endsWith(".apks", true) || n.endsWith(".xapk", true)
        val out = ArrayList<StoredApk>()
        if (saveTo(context) == SaveTo.Custom) {
            val tree = customTree(context)
            if (tree != null) runCatching {
                val kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
                val cols = arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_SIZE, android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
                context.contentResolver.query(kids, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val n = c.getString(1) ?: continue
                        if (!isApk(n)) continue
                        out += StoredApk(n, if (c.isNull(2)) 0L else c.getLong(2), if (c.isNull(3)) 0L else c.getLong(3),
                            uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))
                    }
                }
            }
        }
        // The folder downloads are written to (the app's own space too, for a picked folder or a fallback).
        listOf(apkDir(context)).distinct().forEach { d ->
            d.listFiles()?.filter { it.isFile && isApk(it.name) }?.forEach { f ->
                if (out.none { it.name == f.name }) out += StoredApk(f.name, f.length(), f.lastModified(), file = f)
            }
        }
        return out.sortedByDescending { it.modified }
    }

    /** Opens Android's installer for a stored APK. */
    fun installStored(context: Context, apk: StoredApk) {
        apk.file?.let { install(context.applicationContext, it); return }
        apk.uri?.let { installUri(context.applicationContext, it) }
    }

    /** Deletes a stored APK. */
    fun deleteStored(context: Context, apk: StoredApk): Boolean = runCatching {
        apk.file?.delete() ?: apk.uri?.let { android.provider.DocumentsContract.deleteDocument(context.contentResolver, it) } ?: false
    }.getOrDefault(false)

    private fun deleteInTree(context: Context, name: String) {
        findInTree(context, name)?.let { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, it) } }
    }

    /** Copies a finished download into the picked folder (replacing a file of the same name). */
    private fun copyToTree(context: Context, file: File): Uri? {
        val tree = customTree(context) ?: return null
        deleteInTree(context, file.name)
        return runCatching {
            val doc = android.provider.DocumentsContract.createDocument(context.contentResolver, treeParent(tree), "application/vnd.android.package-archive", file.name) ?: return null
            context.contentResolver.openOutputStream(doc)?.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } }
            doc
        }.onFailure { AppLog.w("Download", "Couldn't copy to the chosen folder: ${it.message}") }.getOrNull()
    }

    fun saveTo(context: Context): SaveTo =
        runCatching { SaveTo.valueOf(prefs(context).getString("save_to2", null) ?: "Internal") }.getOrDefault(SaveTo.Internal)

    fun setSaveTo(context: Context, to: SaveTo) { prefs(context).edit().putString("save_to2", to.name).apply() }

    /** This app's folder on a removable SD card, when one is inserted (null otherwise). */
    fun sdCardDir(context: Context): File? = runCatching {
        context.getExternalFilesDirs(null).drop(1).firstOrNull { d ->
            d != null && android.os.Environment.getExternalStorageState(d) == android.os.Environment.MEDIA_MOUNTED &&
                runCatching { android.os.Environment.isExternalStorageRemovable(d) }.getOrDefault(true)
        }
    }.getOrNull()

    /** Downloads/PORTAL on the phone's shared storage. */
    fun downloadsDir(): File =
        File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "PORTAL")

    /** Android 10 and older need the storage permission to write to the Downloads folder (newer versions don't). */
    fun needsStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 30 && androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) != android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The folder new downloads go to (falls back to the app's own space if the chosen one can't be written). */
    private fun apkDir(context: Context): File {
        fun usable(d: File?): File? = d?.takeIf { (it.isDirectory || it.mkdirs()) && it.canWrite() }
        val chosen = when (saveTo(context)) {
            SaveTo.Internal -> if (needsStoragePermission(context)) null else usable(downloadsDir())
            SaveTo.External -> usable(sdCardDir(context)?.let { File(it, "apks") })
            // A picked folder: the download lands in the app's space first (so it can be resumed and checked), then a
            // copy goes to the folder.
            SaveTo.Custom -> null
        }
        return chosen ?: File(context.cacheDir, "apks").apply { mkdirs() }
    }

    /** Every place a download may be (so files saved before the setting changed are still found and cleaned up). */
    private fun allApkDirs(context: Context): List<File> =
        ((listOf(context.cacheDir) + runCatching { context.getExternalFilesDirs(null).filterNotNull() }.getOrDefault(emptyList()))
            .map { File(it, "apks") } + downloadsDir()).distinct()

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    /** Keyed by game id. */
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val ABI_ALIASES = mapOf(
        // "64bit" / "32bit" with no CPU named: on Android those are the ARM builds.
        "arm64-v8a" to listOf("arm64-v8a", "arm64", "aarch64", "armv8", "64bit", "64-bit", "64_bit"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armeabi", "armv7", "arm32", "32bit", "32-bit", "32_bit"),
        "x86_64" to listOf("x86_64", "x64", "amd64"),
        "x86" to listOf("x86", "i686"),
    )

    /** The CPU a file is built for, judged by its name (null when it doesn't say). */
    fun abiOf(name: String): String? {
        val n = name.lowercase()
        // x86_64 before x86, arm64 before arm, so the longer names win.
        return listOf("x86_64", "arm64-v8a", "armeabi-v7a", "x86").firstOrNull { abi -> ABI_ALIASES.getValue(abi).any { it in n } }
    }

    /** Pick the APK built for this phone's CPU: a matching ABI first, then a universal build, then anything not built for another CPU. */
    fun pickApk(apks: List<ApkAsset>): ApkAsset? {
        if (apks.size <= 1) return apks.firstOrNull()
        for (abi in Build.SUPPORTED_ABIS) {
            apks.firstOrNull { abiOf(it.name) == abi }?.let { return it }
        }
        apks.firstOrNull { it.name.contains("universal", true) }?.let { return it }
        return apks.firstOrNull { abiOf(it.name) == null } ?: apks.first()
    }

    /** Game names for the download manager, by game id. */
    val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Release version of each download, by game id (remembered as the installed version once it's installed). */
    private val versions = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Release file name of each download (remembered once installed, to recommend the same variant next time). */
    private val assets = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The app id the catalog already has for each download's game (nothing to report when the install matches it). */
    private val catalogPackages = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Start (or restart) downloading [apk] for [game]. [version] is the release it comes from, when known. */
    fun download(context: Context, game: Game, apk: ApkAsset, version: String? = null) {
        game.packageName?.trim()?.takeIf { it.isNotEmpty() }?.let { catalogPackages[game.id] = it } ?: catalogPackages.remove(game.id)
        if (version != null) versions[game.id] = version else versions.remove(game.id)
        assets[game.id] = apk.name
        AppLog.i("Download", "Start ${game.name}: ${apk.name}")
        start(context.applicationContext, game, apk, resume = false)
    }

    /** Pause a running download: the part already fetched is kept for [resume]. */
    fun pause(gameId: String) {
        val st = _states.value[gameId] as? DownloadState.Running ?: return
        jobs.remove(gameId)?.cancel()
        _states.update { it + (gameId to DownloadState.Paused(st.fileName, st.progress)) }
    }

    /** Carry on with a paused (or failed) download from where it stopped. */
    fun resume(context: Context, gameId: String): Boolean {
        val (game, apk) = pending[gameId] ?: return false
        start(context.applicationContext, game, apk, resume = true)
        return true
    }

    private fun start(app: Context, game: Game, apk: ApkAsset, resume: Boolean) {
        jobs[game.id]?.cancel()
        names[game.id] = game.name
        pending[game.id] = game to apk
        val before = (_states.value[game.id] as? DownloadState.Paused)?.progress
        _states.update { it + (game.id to DownloadState.Running(apk.name, before)) }
        jobs[game.id] = scope.launch {
            // Count the download on the website, the same as the browser button did (the redirect isn't followed).
            if (!resume) game.links.download?.let { url -> runCatching { noRedirects.newCall(Request.Builder().url(url).build()).execute().close() } }
            val result = runCatching {
                if (!trustedHost(apk.url.toHttpUrlOrNull())) error("This download isn't from GitHub, so it wasn't started.")
                val dir = apkDir(app)
                if (dir != downloadsDir()) dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 7L * 86_400_000) it.delete() }
                val safe = safeName(apk.name)
                val out = File(dir, safe)
                val part = File(dir, "$safe.part")
                if (!resume) part.delete()
                val have = if (part.exists()) part.length() else 0L
                val req = Request.Builder().url(apk.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error("Download failed (${res.code}).")
                    // Redirects (GitHub hands off to its file servers) must stay on GitHub too.
                    if (!trustedHost(res.request.url)) error("The download was sent somewhere other than GitHub, so it was stopped.")
                    val body = res.body ?: error("Download failed.")
                    // 206 = the server sent just the rest; anything else is the whole file again, so start over.
                    val append = have > 0 && res.code == 206
                    val already = if (append) have else 0L
                    val total = body.contentLength().takeIf { it > 0 }?.let { it + already } ?: apk.bytes.takeIf { it > 0 }
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(part, append).use { output ->
                            val buf = ByteArray(64 * 1024)
                            var done = already
                            var lastShown = 0L // elapsedRealtime of the last progress update
                            while (isActive) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                done += n
                                // Time-based, not size-based: on a fast connection the size rule fired dozens of times a second,
                                // each one re-copying the states map and recomposing the downloads UI. ~7 updates a second is smooth.
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastShown >= 150) {
                                    lastShown = now
                                    val pr = total?.let { t -> (done.toFloat() / t).coerceIn(0f, 1f) }
                                    // Only while still running: a pause that just landed keeps its Paused state.
                                    _states.update { m -> if (isActive && m[game.id] is DownloadState.Running) m + (game.id to DownloadState.Running(apk.name, pr)) else m }
                                }
                            }
                        }
                    }
                }
                // Paused (or cancelled) part-way: keep the part file and leave the state as pause/cancel set it.
                if (!isActive) return@launch
                out.delete()
                if (apk.zipped) {
                    // A zipped APK: check the zip against GitHub, then take the APK out of it.
                    val zip = File(dir, "$safe.zip")
                    zip.delete()
                    if (!part.renameTo(zip)) error("Couldn't save the download.")
                    try {
                        checkDownload(apk, zip)
                        unzipApk(zip, out)
                    } finally { zip.delete() }
                } else {
                    if (!part.renameTo(out)) error("Couldn't save the download.")
                    checkDownload(apk, out)
                }
                verify(app, game, apk, out)
                out
            }
            if (!isActive) return@launch
            result.onSuccess { file ->
                AppLog.i("Download", "Done ${game.name}")
                if (saveTo(app) == SaveTo.Custom) copyToTree(app, file)
                _states.update { it + (game.id to DownloadState.Ready(apk.name)) }
                install(app, file)
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                AppLog.e("Download", "Failed ${game.name}", e)
                _states.update { it + (game.id to DownloadState.Failed(e.message ?: "Download failed.")) }
            }
        }
    }

    /**
     * Checks a finished download before the installer sees it: the size and fingerprint GitHub lists for the file, that it
     * is a real app, and (when this game's app is installed) that it's the same app. A file that fails is deleted.
     */
    private fun checkDownload(apk: ApkAsset, file: File) {
        fun fail(msg: String): Nothing { file.delete(); AppLog.w("Download", "Rejected ${apk.name}: $msg"); error(msg) }
        if (apk.bytes > 0 && file.length() != apk.bytes) fail("The download didn't match its size on GitHub. Try again.")
        apk.sha256?.let { want ->
            val md = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
            val got = md.digest().joinToString("") { "%02x".format(it) }
            if (got != want) fail("The download didn't match GitHub's fingerprint for it, so it wasn't installed.")
        }
    }

    /**
     * Takes the APK out of a downloaded zip into [out]. With several APKs inside, the one for this phone's CPU is used
     * (same choice as for release files). Capped at 4 GB so a broken zip can't fill the phone.
     */
    private fun unzipApk(zip: File, out: File) {
        java.util.zip.ZipFile(zip).use { z ->
            val apks = z.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".apk", true) && !it.name.contains("__MACOSX") }.toList()
            if (apks.isEmpty()) error("This zip doesn't have an APK inside, so there's nothing to install.")
            val chosen = pickApk(apks.map { ApkAsset(it.name.substringAfterLast('/'), it.size, "", 0) })
            val entry = apks.firstOrNull { it.name.substringAfterLast('/') == chosen?.name } ?: apks.first()
            val limit = 4L shl 30
            z.getInputStream(entry).use { input ->
                java.io.FileOutputStream(out).use { output ->
                    val buf = ByteArray(1 shl 16)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n
                        if (total > limit) { output.close(); out.delete(); error("The APK in this zip is too big to be real.") }
                        output.write(buf, 0, n)
                    }
                }
            }
        }
    }

    private fun verify(app: Context, game: Game, apk: ApkAsset, file: File) {
        fun fail(msg: String): Nothing { file.delete(); AppLog.w("Download", "Rejected ${apk.name}: $msg"); error(msg) }
        val pm = app.packageManager
        val archive = runCatching { pm.getPackageArchiveInfo(file.path, 0) }.getOrNull() ?: fail("This file isn't a valid Android app.")
        // PORTAL's own update: it has to be PORTAL (Android also checks it's signed with the same key when installing).
        if (game.id == AppUpdate.ID) {
            if (archive.packageName != app.packageName) fail("This download isn't PORTAL (${archive.packageName}), so it wasn't installed.")
            return
        }
        val linked = linkedPackages[game.id]
        val linkedInstalled = linked != null && runCatching { pm.getPackageInfo(linked, 0) }.isSuccess
        if (linkedInstalled && archive.packageName != linked) {
            fail("This download is a different app (${archive.packageName}) than the installed port ($linked), so it wasn't installed.")
        }
        val known = PortDetector.appIds(game)
        if (known.isNotEmpty() && archive.packageName !in known) AppLog.w("Download", "${apk.name} is ${archive.packageName}, catalog lists ${known.joinToString()}")
    }

    /** Stop a download (or clear a finished one) and delete its file. */
    fun cancel(gameId: String, context: Context? = null) {
        jobs.remove(gameId)?.cancel()
        val st = _states.value[gameId]
        pending.remove(gameId)
        _states.update { it - gameId }
        val app = context?.applicationContext ?: return
        val name = when (st) {
            is DownloadState.Running -> st.fileName
            is DownloadState.Paused -> st.fileName
            is DownloadState.Kept -> st.fileName
            else -> null
        } ?: return
        scope.launch {
            val f = fileFor(app, name)
            File(f.parentFile, f.name + ".part").delete()
            if (st is DownloadState.Kept) { f.delete(); deleteInTree(app, safeName(name)) }
        }
    }

    /**
     * Run when the app comes back to the front (e.g. after the system installer): any downloaded APK whose app is now
     * installed at that version or newer is finished, so its file is deleted, its button goes back to normal (no stuck
     * "Install") and its update is marked done. Files left over for more than a day are deleted too.
     */
    fun sweep(context: Context) {
        onAppResumed(context.applicationContext)
        scope.launch { sweepNow(context.applicationContext) }
    }

    private suspend fun sweepNow(app: Context) {
        val dirs = allApkDirs(app)
        val pm = app.packageManager
        for ((gameId, st) in _states.value) {
            if (st !is DownloadState.Ready) continue
            val f = fileFor(app, st.fileName)
            if (!f.exists()) { _states.update { it - gameId }; continue }
            val archive = runCatching { pm.getPackageArchiveInfo(f.path, 0) }.getOrNull() ?: continue
            val installed = runCatching { pm.getPackageInfo(archive.packageName, 0) }.getOrNull() ?: continue
            val done = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode >= archive.longVersionCode
                else @Suppress("DEPRECATION") (installed.versionCode >= archive.versionCode)
            if (done) {
                // A copy in a picked folder is the one that's kept: the app's own copy goes either way.
                val inTree = findInTree(app, f.name) != null
                if (inTree) f.delete()
                if (autoDelete(app)) { f.delete(); if (inTree) deleteInTree(app, safeName(st.fileName)); _states.update { it - gameId } }
                else _states.update { it + (gameId to DownloadState.Kept(st.fileName)) }
                pending.remove(gameId)
                // PORTAL's own update (normally the app restarts before this): nothing to link or report.
                if (gameId == AppUpdate.ID) continue
                rememberInstalled(app, gameId, versions[gameId] ?: archive.versionName)
                // Anonymous Statistics: this port's release installs as this exact app id (the file was checked against
                // GitHub's fingerprint before installing), so every copy of PORTAL can recognise it for certain.
                // (Not when the catalog already lists this exact app id for the port: that's already known.)
                if (catalogPackages[gameId] != archive.packageName) {
                    Stats.reportPackage(app, gameId, archive.packageName, assets[gameId] ?: st.fileName, versions[gameId] ?: archive.versionName)
                }
                assets[gameId]?.let { a -> app.getSharedPreferences("installed_assets", Context.MODE_PRIVATE).edit().putString(gameId, a).apply() }
                // Linked to its game right away, so its page shows Play (not Install) without a rescan.
                kotlinx.coroutines.withContext(Dispatchers.Main) { justInstalled.tryEmit(gameId to archive.packageName) }
                kotlinx.coroutines.withContext(Dispatchers.Main) { PortUpdates.markUpdated(app, gameId) }
            }
        }
        // Old leftovers go after a day (a week when APKs are being kept); unfinished parts are left for resuming.
        val maxAge = if (autoDelete(app)) 86_400_000L else 7L * 86_400_000L
        // With auto-delete off, files in the Downloads folder are the user's to keep: only the app's own folders are swept.
        dirs.filter { autoDelete(app) || it != downloadsDir() }
            .forEach { dir -> dir.listFiles()?.forEach { if (!it.name.endsWith(".part") && System.currentTimeMillis() - it.lastModified() > maxAge) it.delete() } }
    }

    /** The release file last installed through the app for a game (e.g. "PaperCut-US.apk"), if any. */
    fun installedAsset(context: Context, gameId: String): String? =
        context.getSharedPreferences("installed_assets", Context.MODE_PRIVATE).getString(gameId, null)

    /** (game id, package) of each port the app has just seen installed, for linking it to its game. */
    val justInstalled = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)

    /** The release version last installed through the app for each game (for the compatibility report). */
    fun installedVersion(context: Context, gameId: String): String? =
        context.getSharedPreferences("installed_versions", Context.MODE_PRIVATE).getString(gameId, null)

    private fun rememberInstalled(context: Context, gameId: String, version: String?) {
        if (version.isNullOrBlank()) return
        context.getSharedPreferences("installed_versions", Context.MODE_PRIVATE).edit().putString(gameId, version).apply()
    }

    private fun safeName(fileName: String) =
        fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".apk", true)) it else "$it.apk" }

    private fun fileFor(context: Context, fileName: String): File {
        val name = safeName(fileName)
        return allApkDirs(context).map { File(it, name) }.firstOrNull { it.exists() || File(it.parentFile, it.name + ".part").exists() }
            ?: File(apkDir(context), name)
    }

    /** Open the system installer for an already-downloaded file again (e.g. after granting permission). */
    fun installAgain(context: Context, fileName: String): Boolean {
        val f = fileFor(context, fileName)
        if (f.exists()) { install(context.applicationContext, f); return true }
        // Kept in a picked folder: hand the installer that file.
        val doc = findInTree(context, safeName(fileName)) ?: return false
        installUri(context.applicationContext, doc)
        return true
    }

    /** True when Android lets this app hand APKs to the installer. If not, [askPermission] opens the switch for it. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun askPermission(context: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun install(context: Context, file: File) =
        installUri(context, FileProvider.getUriForFile(context, "${context.packageName}.files", file))

    /*
     * One installer at a time. Android's installer can't cope with a second APK handed to it while one is still on
     * screen (e.g. Play Protect is still checking the first): the two share its window, and cancelling the second
     * left the first stuck "installing". So while an installer is up, further APKs wait here, and the next one opens
     * once the app is back in front (the installer finished or was dismissed).
     */
    private val waiting = ArrayDeque<Uri>()
    /** When the installer was last opened (elapsedRealtime), or 0 when none is up. */
    private var installerOpenedAt = 0L

    private fun installerUp(): Boolean {
        val at = installerOpenedAt
        // Forgotten after 10 minutes, in case the app never saw the installer close.
        return at != 0L && android.os.SystemClock.elapsedRealtime() - at < 10 * 60_000L
    }

    /** PORTAL's own window, while it's open: the installer is started from it so it reports back when it closes. */
    @Volatile var host: java.lang.ref.WeakReference<android.app.Activity>? = null
    const val REQ_INSTALL = 0x1A57

    /**
     * The installer reported back (installed, failed, cancelled, or dismissed by tapping outside it): it's gone, so
     * the next waiting APK gets its turn.
     */
    fun onInstallerResult(context: Context) {
        synchronized(waiting) { installerOpenedAt = 0L }
        AppLog.i("Download", "Installer closed")
        next(context.applicationContext)
    }

    /** The app is in front again: the installer (if one was up) is done, so the next waiting APK gets its turn. */
    private fun onAppResumed(app: Context) {
        val opened = synchronized(waiting) { installerOpenedAt }
        if (opened != 0L && android.os.SystemClock.elapsedRealtime() - opened < 1500L) {
            // A resume straight after opening the installer can be the app's own window settling, not the installer
            // closing. It used to be ignored outright, so tapping outside the installer within that moment left it
            // "up" for ten minutes and every Install after that just waited. Look again shortly instead: if PORTAL has
            // its window back by then, nothing is on top of it.
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            handler.postDelayed({
                val stillOpened = synchronized(waiting) { installerOpenedAt == opened }
                if (stillOpened && host?.get()?.hasWindowFocus() == true) {
                    synchronized(waiting) { installerOpenedAt = 0L }
                    next(app)
                }
            }, 1600L)
            return
        }
        synchronized(waiting) { installerOpenedAt = 0L }
        next(app)
    }

    private fun next(app: Context) {
        val next = synchronized(waiting) {
            if (installerUp()) return
            waiting.removeFirstOrNull()
        } ?: return
        // A moment's pause so the app is properly in front before the next installer opens over it, and not while
        // Android is still installing the last one (Play Protect's check can hand back to the app before it's done).
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val attempt = object : Runnable {
            var tries = 0
            override fun run() {
                if (stillInstalling(app) && tries++ < 80) { handler.postDelayed(this, 1500L); return }
                installUri(app, next)
            }
        }
        handler.postDelayed(attempt, 600L)
    }

    /** True while Android is still installing an APK this app handed over (best effort: false if it can't tell). */
    private fun stillInstalling(app: Context): Boolean = runCatching {
        app.packageManager.packageInstaller.allSessions.any { it.isActive && it.installerPackageName == app.packageName }
    }.getOrDefault(false)

    private fun installUri(context: Context, uri: Uri) {
        val activity = host?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        synchronized(waiting) {
            // Marked as up, but PORTAL has its own window back (nothing on top of it): the installer is long gone and
            // the app just never heard about it. Don't make this Install wait on it.
            if (installerUp() && activity?.hasWindowFocus() == true &&
                android.os.SystemClock.elapsedRealtime() - installerOpenedAt > 2500L) {
                AppLog.i("Download", "Installer was marked open but isn't: opening again")
                installerOpenedAt = 0L
            }
            if (installerUp()) {
                if (uri !in waiting) waiting.addLast(uri)
                AppLog.i("Download", "Installer busy: ${waiting.size} waiting")
                return
            }
            installerOpenedAt = android.os.SystemClock.elapsedRealtime()
            waiting.remove(uri)
        }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Ask the installer to report back when it closes, however it closes (MainActivity.onActivityResult).
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        runCatching {
            @Suppress("DEPRECATION")
            if (activity != null) activity.startActivityForResult(i, REQ_INSTALL)
            else context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { synchronized(waiting) { installerOpenedAt = 0L } }
    }
}
