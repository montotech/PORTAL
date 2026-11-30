package games.androidports.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import games.androidports.core.Game
import games.androidports.core.GithubRef

/**
 * Updates to PORTAL itself (not ports). Looks at the newest full releases on PORTAL's own GitHub repo
 * ([BuildConfig.RELEASE_REPO], "owner/repo"; empty = never checks) and, when one is newer than this build, shows it in
 * the app: a badge at the top of Home, the version row at the top of Settings and a one-time dot on the Home tab. It
 * never sends a system notification.
 *
 * A release counts when its tag is a version (v0.2.0 or 0.2.0) higher than this build's [BuildConfig.VERSION_NAME],
 * it isn't a draft or pre-release, and it has an APK. Installing goes through the download manager like a port, and
 * Android's own installer then asks to update.
 */
object AppUpdate {
    /** The download manager's id for PORTAL's own update. */
    const val ID = "portal-app-update"
    private const val PREFS = "app_update"
    private const val SEEN = "seen_tag"
    /** How often a check may go to GitHub (the app also checks each time it comes back to the front, at most this often). */
    private const val EVERY_MS = 3 * 3_600_000L

    /** A newer full release of PORTAL with an APK for this device, or null (none, or not checked yet). */
    var available by mutableStateOf<Found?>(null)
        private set
    /** True once a check has completed (so Settings can say "Up To Date"). */
    var checked by mutableStateOf(false)
        private set
    /** The release tag the player has already seen on Home (so the dock's dot shows once per release). */
    private var seenTag by mutableStateOf<String?>(null)
    private var lastCheck = 0L
    private var loaded = false

    class Found(val tag: String, val version: String, val apk: ApkAsset)

    /** The Home tab's dot: a new PORTAL version the player hasn't seen on Home yet. */
    val hasUnseen: Boolean get() = available?.let { it.tag != seenTag } == true

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    private fun repo(): GithubRef? {
        val parts = BuildConfig.RELEASE_REPO.trim().removePrefix("https://github.com/").trim('/').split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) return null
        return GithubRef(parts[0], parts[1], "https://github.com/${parts[0]}/${parts[1]}")
    }

    /** True when there's a repo to check (the badge and status only appear then). */
    val enabled: Boolean get() = repo() != null

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        seenTag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SEEN, null)
    }

    /** Home is showing: the current release counts as seen, so the dock's dot goes away (the badge stays). */
    fun markSeen(context: Context) {
        val tag = available?.tag ?: return
        if (tag == seenTag) return
        seenTag = tag
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SEEN, tag).apply()
    }

    /** Checks GitHub if the last check was a while ago (or [force]). Quiet on failure: it just tries again later. */
    suspend fun checkIfStale(context: Context, force: Boolean = false) {
        load(context)
        val ref = repo() ?: return
        val now = System.currentTimeMillis()
        if (!force && checked && now - lastCheck < EVERY_MS) return
        lastCheck = now
        val releases = runCatching { ReleaseFetcher.load(ref, maxAgeMs = if (force) 60_000L else EVERY_MS) }
            .onFailure { AppLog.w("AppUpdate", "Couldn't check for a new PORTAL: ${it.message}") }
            .getOrNull() ?: return
        val mine = parts(currentVersion)
        val best = releases.asSequence()
            .filter { !it.prerelease }
            .mapNotNull { r ->
                val v = parts(r.tag).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val apk = ApkInstaller.pickApk(r.apks.filter { !it.zipped }) ?: return@mapNotNull null
                Triple(r, v, apk)
            }
            .filter { (_, v, _) -> newer(v, mine) }
            .sortedWith { a, b -> compare(b.second, a.second) }
            .firstOrNull()
        available = best?.let { (r, v, apk) -> Found(r.tag, v.joinToString("."), apk) }
        checked = true
        if (best != null) AppLog.i("AppUpdate", "PORTAL ${available?.version} is available (this is $currentVersion)")
    }

    /**
     * Downloads the new version in the download manager; when it's done, Android's installer asks to update. Already
     * downloaded: opens the installer again. Without permission to install apps yet: asks for that first.
     */
    fun start(context: Context) {
        val found = available ?: return
        if (!ApkInstaller.canInstall(context)) { ApkInstaller.askPermission(context); return }
        when (val st = ApkInstaller.states.value[ID]) {
            is DownloadState.Running -> return
            is DownloadState.Ready -> if (ApkInstaller.installAgain(context, st.fileName)) return
            is DownloadState.Paused -> if (ApkInstaller.resume(context, ID)) return
            else -> {}
        }
        val game = Game(id = ID, name = "PORTAL ${found.version}", cover = "appicon:${context.packageName}")
        ApkInstaller.download(context, game, found.apk, found.tag)
    }

    private val NUM = Regex("""\d+(\.\d+)*""")
    private fun parts(s: String): List<Int> = NUM.find(s)?.value?.split('.')?.mapNotNull { it.toIntOrNull() }.orEmpty()
    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return 0
    }
    private fun newer(a: List<Int>, b: List<Int>) = compare(a, b) > 0
}
