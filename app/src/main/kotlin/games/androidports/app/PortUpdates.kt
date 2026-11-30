package games.androidports.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import games.androidports.core.Game
import games.androidports.core.GithubRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * Finds newer releases of installed ports. The app keeps a small watch list (game, package, GitHub repo) in
 * SharedPreferences so the background check works without loading the catalog; results are stored there too, so the
 * Library's Update buttons show up right away on launch.
 *
 * Every 12 hours (on any network) a background job checks the watch list against GitHub and posts one notification
 * listing the ports with updates. 12 hours keeps well under GitHub's anonymous rate limit while still catching a new
 * release the same day.
 */
object PortUpdates {
    private const val PREFS = "port_updates"
    private const val WATCH = "watch"
    private const val FOUND = "found"
    private const val NOTIFIED = "notified"
    private const val LAST_CHECK = "last_check"
    private const val CHANNEL = "port_updates"
    private const val WORK = "androidports-port-updates"

    /** Game id → newer release tag. Observed by the UI. */
    val available = mutableStateMapOf<String, String>()

    /** Game id → the update tag the player has already seen on the Library page (so the dock's dot stays off for it). */
    private val seen = mutableStateMapOf<String, String>()
    private const val SEEN = "seen"

    /** True when there's an update the player hasn't seen on the Library page yet: the green dot on the Library tab. */
    val hasUnseen: Boolean get() = available.any { (gid, tag) -> seen[gid] != tag }

    /** The Library page is showing: every update listed now counts as seen. */
    fun markSeen(context: Context) {
        if (!hasUnseen) return
        available.forEach { (gid, tag) -> seen[gid] = tag }
        prefs(context).edit().putString(SEEN, writeMap(seen.toMap())).apply()
    }
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        notifyOn = prefs(context).getBoolean(NOTIFY_ON, true)
        available.clear()
        available.putAll(readMap(prefs(context).getString(FOUND, "")))
        seen.clear()
        seen.putAll(readMap(prefs(context).getString(SEEN, "")))
    }

    /** Called whenever installed ports or the catalog change. */
    fun watch(context: Context, installed: Map<String, String>, games: (String) -> Game?) {
        val lines = installed.mapNotNull { (gid, pkg) ->
            val g = games(gid) ?: return@mapNotNull null
            val ref = g.links.github ?: return@mapNotNull null
            listOf(gid, pkg, ref.owner, ref.repo, g.name.replace('\t', ' ').replace('\n', ' '), if (g.flags.preRelease) "pre" else "").joinToString("\t")
        }
        prefs(context).edit().putString(WATCH, lines.joinToString("\n")).apply()
        // Forget results for ports that are no longer installed.
        val keep = installed.keys
        if (available.keys.any { it !in keep }) {
            available.keys.filter { it !in keep }.forEach { available.remove(it) }
            saveFound(context)
        }
    }

    /** Schedules the 12-hour background check (kept if already scheduled). */
    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<PortUpdateJob>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /**
     * Pull-to-refresh on the Library. GitHub allows about 60 anonymous requests an hour per network, so answers younger
     * than 2 minutes are reused: pulling again and again costs nothing extra.
     */
    suspend fun refreshNow(context: Context) { checkAll(context, maxAgeMs = 2 * 60_000L) }

    fun notificationsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** True when the last update check is older than [minAgeMs] (or there hasn't been one yet). */
    fun isStale(context: Context, minAgeMs: Long = 30 * 60_000L): Boolean =
        System.currentTimeMillis() - prefs(context).getLong(LAST_CHECK, 0L) >= minAgeMs

    /** Checks now if the last check is older than [minAgeMs] (used when the Library opens). */
    suspend fun checkIfStale(context: Context, minAgeMs: Long = 30 * 60_000L) {
        val last = prefs(context).getLong(LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < minAgeMs) return
        checkAll(context)
    }

    /** Returns the ports that newly got an update since the last notification. */
    suspend fun checkAll(context: Context, maxAgeMs: Long = 10 * 60_000L): List<String> {
        load(context)
        val entries = prefs(context).getString(WATCH, "").orEmpty().lines().mapNotNull { l ->
            val p = l.split('\t')
            if (p.size < 5) null else Watch(p[0], p[1], GithubRef(p[2], p[3], "https://github.com/${p[2]}/${p[3]}"), p[4], p.getOrNull(5) == "pre")
        }
        val found = HashMap<String, String>()
        var anyOk = false
        // A few ports at a time instead of one after another: with a dozen installed ports the check used to be a dozen
        // network round trips in a row. Kept small so it stays polite to GitHub (and its rate limit).
        val gate = Semaphore(4)
        val results = coroutineScope {
            entries.map { w ->
                async(Dispatchers.IO) {
                    gate.withPermit { w to runCatching { newerRelease(context, w.pkg, w.ref, maxAgeMs, w.pre) } }
                }
            }.awaitAll()
        }
        for ((w, r) in results) {
            if (r.isSuccess) anyOk = true
            r.getOrNull()?.let { found[w.gameId] = it }
        }
        if (entries.isEmpty() || anyOk) {
            available.clear()
            available.putAll(found)
            saveFound(context)
            prefs(context).edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply()
        }
        val notified = readMap(prefs(context).getString(NOTIFIED, ""))
        val fresh = entries.filter { found[it.gameId] != null && notified[it.gameId] != found[it.gameId] }.map { it.name }
        prefs(context).edit().putString(NOTIFIED, writeMap(found)).apply()
        return fresh
    }

    /** The newest release's tag when it is newer than what's installed, else null. */
    private suspend fun newerRelease(context: Context, pkg: String, ref: GithubRef, maxAgeMs: Long, pre: Boolean = false): String? {
        val info = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull() ?: return null
        // Zip-only releases count only for pre-release ports (the only ones the app unzips).
        val releases = ReleaseFetcher.load(ref, maxAgeMs).filter { r -> pre || r.apks.any { !it.zipped } }
        val rel = releases.firstOrNull { !it.prerelease } ?: releases.firstOrNull() ?: return null
        return if (isNewer(rel.tag, rel.published, info.versionName, info.lastUpdateTime)) rel.tag else null
    }

    /**
     * Compares version numbers when both the tag and the installed version have them (v1.4.2 vs 1.4.1);
     * otherwise a release published after the app was last installed or updated counts as newer.
     */
    fun isNewer(tag: String, published: String, installedVersion: String?, installedAt: Long): Boolean {
        val a = versionParts(tag)
        val b = versionParts(installedVersion)
        if (a.isNotEmpty() && b.isNotEmpty() && !looksLikeDate(a) && !looksLikeDate(b)) {
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
        val pub = runCatching { LocalDate.parse(published) }.getOrNull() ?: return false
        val inst = Instant.ofEpochMilli(installedAt).atZone(ZoneOffset.UTC).toLocalDate()
        return pub.isAfter(inst)
    }

    /** Whether a release [tag] and an installed version name are the same version (v1.4.2 vs 1.4.2); null if unsure. */
    fun sameVersion(tag: String, installedVersion: String?): Boolean? {
        val a = versionParts(tag)
        val b = versionParts(installedVersion)
        if (a.isEmpty() || b.isEmpty()) return null
        return (0 until maxOf(a.size, b.size)).all { a.getOrElse(it) { 0 } == b.getOrElse(it) { 0 } }
    }

    private val VERSION = Regex("""\d+(?:\.\d+)+|\d+""")
    private fun versionParts(s: String?): List<Int> =
        s?.let { VERSION.find(it)?.value }?.split('.')?.mapNotNull { it.toIntOrNull() }.orEmpty()
    private fun looksLikeDate(p: List<Int>) = p.firstOrNull()?.let { it in 2000..2100 } == true

    /**
     * Settings › Ports › Update Notifications: PORTAL's own switch for port update notifications (on by default), apart
     * from Android's permission. Kept in this small file so the background check can read it.
     */
    var notifyOn by mutableStateOf(true)
        private set
    private const val NOTIFY_ON = "notify_on"

    fun setNotifyOn(context: Context, on: Boolean) {
        notifyOn = on
        prefs(context).edit().putBoolean(NOTIFY_ON, on).apply()
    }

    fun notify(context: Context, names: List<String>) {
        if (names.isEmpty()) return
        if (!prefs(context).getBoolean(NOTIFY_ON, true)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Port updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "New versions of ports you have installed"
            })
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            putExtra(EXTRA_OPEN, "Library")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = open?.let { PendingIntent.getActivity(context, 7, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val title = if (names.size == 1) "Update available: ${names[0]}" else "${names.size} port updates available"
        val n = NotificationCompat.Builder(context, CHANNEL)
            // Only PORTAL's one-colour mark (status bar and notification); no full-colour app icon, so it stays quiet.
            .setSmallIcon(R.drawable.ic_stat_portal)
            .setContentTitle(title)
            .setContentText(names.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(names.joinToString(", ")))
            .setAutoCancel(true)
            .apply { pi?.let { setContentIntent(it) } }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(4201, n) }
    }

    const val EXTRA_OPEN = "open_tab"

    /**
     * Downloads the latest release's APK for [game] and opens the installer. When that release has more than one APK
     * (e.g. separate US / EU / JP builds), the player picks one in [ApkChooser], with the best match recommended.
     */
    suspend fun downloadLatest(context: Context, game: Game): Boolean {
        val ref = game.links.github ?: return false
        val releases = runCatching { ReleaseFetcher.load(ref) }.getOrDefault(emptyList())
        val rel = releases.latestFor(game) ?: return false
        if (!ApkInstaller.canInstall(context)) {
            android.widget.Toast.makeText(context, "Allow PORTAL to install apps, then tap Update again.", android.widget.Toast.LENGTH_LONG).show()
            ApkInstaller.askPermission(context)
            return true
        }
        if (rel.apks.size > 1) { ApkChooser.ask(context, game, rel); return true }
        val apk = ApkInstaller.pickApk(rel.apks) ?: return false
        ApkInstaller.download(context, game, apk, rel.tag)
        return true
    }

    /** An update was just installed: stop offering it. */
    fun markUpdated(context: Context, gameId: String) {
        if (available.remove(gameId) != null) saveFound(context)
    }

    private class Watch(val gameId: String, val pkg: String, val ref: GithubRef, val name: String, val pre: Boolean = false)

    private fun saveFound(c: Context) = prefs(c).edit().putString(FOUND, writeMap(available.toMap())).apply()
    private fun readMap(s: String?): Map<String, String> = s.orEmpty().lines().mapNotNull { l ->
        val i = l.indexOf('\t'); if (i > 0) l.substring(0, i) to l.substring(i + 1) else null
    }.toMap()
    private fun writeMap(m: Map<String, String>) = m.entries.joinToString("\n") { "${it.key}\t${it.value}" }
}

class PortUpdateJob(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val fresh = runCatching { PortUpdates.checkAll(applicationContext) }.getOrElse { return Result.retry() }
        PortUpdates.notify(applicationContext, fresh)
        return Result.success()
    }
}
