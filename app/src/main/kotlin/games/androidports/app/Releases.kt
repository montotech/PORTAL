package games.androidports.app

import games.androidports.core.GithubRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * [sha256] is GitHub's fingerprint of the file (lower-case hex), when it gives one; the download is checked against it.
 * [zipped]: a .zip holding the APK (pre-release ports often ship that way); the app unzips it and installs the APK inside.
 */
data class ApkAsset(val name: String, val bytes: Long, val url: String, val downloads: Int, val sha256: String? = null, val zipped: Boolean = false)

data class ReleaseInfo(
    val tag: String,
    val title: String,
    val prerelease: Boolean,
    /** ISO date (yyyy-MM-dd). */
    val published: String,
    val apks: List<ApkAsset>,
)

/**
 * The files of a release this game can install: APKs, plus zipped APKs for pre-release ports (the Softr "Pre-Release"
 * / "No Obtainium" toggle). Releases left with nothing are dropped.
 */
fun List<ReleaseInfo>.forGame(game: games.androidports.core.Game): List<ReleaseInfo> =
    mapNotNull { r ->
        val files = r.apks.filter { !it.zipped || game.flags.preRelease }
        if (files.isEmpty()) null else if (files.size == r.apks.size) r else r.copy(apks = files)
    }

/** The latest stable release (else the latest pre-release) this game can install. */
fun List<ReleaseInfo>.latestFor(game: games.androidports.core.Game): ReleaseInfo? =
    forGame(game).let { l -> l.firstOrNull { !it.prerelease } ?: l.firstOrNull() }

/** Fetches a game's recent GitHub releases that ship an .apk, newest first (pre-releases included). Cached for a few minutes. */
object ReleaseFetcher {
    private val client = Http.with(10, 15)
    private class Entry(val at: Long, val releases: List<ReleaseInfo>, val etag: String? = null)
    private val cache = ConcurrentHashMap<String, Entry>()
    private const val TTL = 10 * 60_000L

    /**
     * Where answers are kept between runs (set by the app at start). GitHub answers "not modified" (304) to a request that
     * repeats the ETag of the last answer, and those don't count against its 60-an-hour limit, so a re-check that finds
     * nothing new is free, including the background check, which starts from scratch every time it runs.
     */
    @Volatile var diskDir: java.io.File? = null
    private fun diskFile(key: String) = diskDir?.let { java.io.File(it, key.replace('/', '_') + ".json") }
    private fun readDisk(key: String): Pair<String, String>? {
        val t = runCatching { diskFile(key)?.takeIf { it.isFile }?.readText() }.getOrNull() ?: return null
        val i = t.indexOf('\n')
        return if (i > 0) t.substring(0, i) to t.substring(i + 1) else null
    }
    private fun writeDisk(key: String, etag: String, body: String) {
        runCatching { diskFile(key)?.let { f -> f.parentFile?.mkdirs(); f.writeText(etag + "\n" + body) } }
    }

    /** Releases already fetched in the last few minutes, without going to the network (null if none). */
    fun cached(ref: GithubRef): List<ReleaseInfo>? =
        cache["${ref.owner}/${ref.repo}"]?.takeIf { System.currentTimeMillis() - it.at < TTL }?.releases

    suspend fun load(ref: GithubRef, maxAgeMs: Long = TTL): List<ReleaseInfo> {
        val key = "${ref.owner}/${ref.repo}"
        val mem = cache[key]
        mem?.takeIf { System.currentTimeMillis() - it.at < maxAgeMs }?.let { return it.releases }
        val entry = withContext(Dispatchers.IO) {
            val disk = if (mem?.etag == null) readDisk(key) else null
            val etag = mem?.etag ?: disk?.first
            fun request(url: String) = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .apply { if (etag != null) header("If-None-Match", etag) }
                .build()
            // PORTAL's own server first: it asks GitHub with a signed-in token and keeps each answer for a few minutes, so
            // the phone isn't held to GitHub's anonymous 60-an-hour limit (shared by everyone on the same network). If it
            // can't be reached or has no answer, ask GitHub directly like before.
            val viaServer = runCatching {
                client.newCall(request("${BuildConfig.API_URL}/v1/gh/releases?repo=$key&per_page=15")).execute()
            }.getOrNull()
            val response = if (viaServer != null && (viaServer.code == 200 || viaServer.code == 304)) viaServer else {
                viaServer?.close()
                client.newCall(request("https://api.github.com/repos/$key/releases?per_page=15")).execute()
            }
            response.use { res ->
                // Nothing changed since the saved answer: reuse it.
                if (res.code == 304 && etag != null) {
                    val saved = mem?.releases ?: parse(disk!!.second)
                    return@use Entry(System.currentTimeMillis(), saved, etag)
                }
                if (res.code == 403 || res.code == 429) throw IOException("GitHub is rate-limiting requests. Try again in a bit.")
                if (!res.isSuccessful) throw IOException("GitHub returned ${res.code}")
                val body = res.body?.string().orEmpty()
                val parsed = parse(body)
                val newTag = res.header("ETag")
                if (newTag != null) writeDisk(key, newTag, body)
                Entry(System.currentTimeMillis(), parsed, newTag)
            }
        }
        cache[key] = entry
        return entry.releases
    }

    private fun parse(json: String): List<ReleaseInfo> {
        val arr = JSONArray(json)
        val out = ArrayList<ReleaseInfo>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val assets = r.optJSONArray("assets") ?: continue
            val apks = ArrayList<ApkAsset>()
            val zips = ArrayList<ApkAsset>()
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val name = a.optString("name")
                val digest = a.optString("digest").takeIf { it.startsWith("sha256:", true) }?.substringAfter(':')?.lowercase()
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apks += ApkAsset(name, a.optLong("size"), a.optString("browser_download_url"), a.optInt("download_count"), digest)
                } else if (name.endsWith(".zip", ignoreCase = true)) {
                    zips += ApkAsset(name, a.optLong("size"), a.optString("browser_download_url"), a.optInt("download_count"), digest, zipped = true)
                }
            }
            // A release with real APKs offers those; one with only zips offers the zips (used by pre-release ports).
            if (apks.isEmpty()) apks += zips
            if (apks.isEmpty()) continue
            val tag = r.optString("tag_name")
            out += ReleaseInfo(
                tag = tag,
                title = r.optString("name").ifBlank { tag },
                prerelease = r.optBoolean("prerelease"),
                published = r.optString("published_at").take(10),
                apks = apks,
            )
        }
        return out
    }
}

fun formatBytes(b: Long): String = when {
    b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9)
    b >= 1_000_000 -> "%.1f MB".format(b / 1e6)
    b >= 1_000 -> "%.0f KB".format(b / 1e3)
    else -> "$b B"
}
