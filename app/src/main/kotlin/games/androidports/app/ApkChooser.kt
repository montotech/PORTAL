package games.androidports.app

import android.content.Context
import android.os.Build
import androidx.compose.runtime.mutableStateListOf
import games.androidports.core.Game

/**
 * Picking which APK to update to when one release has several (e.g. paper-cut's US, EU and JP builds). The app asks
 * in a small window (shown by the app's root), with the best match recommended:
 * 1. the build for this phone's CPU (64-bit over 32-bit), when the files are built for different CPUs,
 * 2. else the same variant as the one installed through the app (US stays US),
 * 3. else the phone's own region.
 */
object ApkChooser {
    class Option(val apk: ApkAsset, val recommended: Boolean, val reason: String?, val fits: Boolean)
    /** [update]: the port is already installed (the window says Update), else it's a first install (Install). */
    class Request(val game: Game, val release: ReleaseInfo, val options: List<Option>, val update: Boolean)

    /** Waiting questions, first one shown (Update All can queue several). */
    val queue = mutableStateListOf<Request>()

    fun ask(context: Context, game: Game, release: ReleaseInfo, update: Boolean = true) {
        if (queue.any { it.game.id == game.id }) return
        queue += Request(game, release, rank(context, game, release.apks), update)
    }

    fun pick(context: Context, req: Request, apk: ApkAsset) {
        queue.remove(req)
        ApkInstaller.download(context, req.game, apk, req.release.tag)
    }

    fun dismiss(req: Request) { queue.remove(req) }

    private val NOISE = setOf("apk", "zip", "release", "signed", "unsigned", "android", "app", "build", "final", "latest", "v")
    private val REGIONS = mapOf(
        "us" to setOf("us", "usa", "na", "ntsc", "ntscu", "en"),
        "eu" to setOf("eu", "eur", "europe", "pal", "uk"),
        "jp" to setOf("jp", "jpn", "japan", "ja", "ntscj"),
    )

    /** The words in a file name that aren't the version number or filler ("PaperCut-US-v1.2.apk" → papercut, us). */
    private fun tokens(name: String): Set<String> =
        name.substringBeforeLast('.').lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() && it !in NOISE && !it.all(Char::isDigit) && !Regex("v?\\d+([._]\\d+)*[a-z]?").matches(it) }
            .toSet()

    private fun regionOf(t: Set<String>): String? = REGIONS.entries.firstOrNull { (_, words) -> t.any { it in words } }?.key

    fun rank(context: Context, game: Game, apks: List<ApkAsset>): List<Option> {
        val all = apks.map { it to tokens(it.name) }
        // Words every file shares (the game's name) don't tell the builds apart.
        val shared = all.map { it.second }.reduceOrNull { a, b -> a intersect b }.orEmpty()
        val distinct = all.map { (a, t) -> a to (t - shared) }
        val fits = apks.associateWith { a -> ApkInstaller.abiOf(a.name).let { it == null || it in Build.SUPPORTED_ABIS } }

        var pick: ApkAsset? = null
        var reason: String? = null
        // 1. The build for this phone's CPU, when the files differ by CPU (64-bit over 32-bit): the closest match to the
        // device always wins, even over the variant installed before. If several files share that CPU (US / EU builds
        // of the 64-bit version, say), the steps below choose among just those.
        var pool = apks
        var cpuReason: String? = null
        if (apks.any { ApkInstaller.abiOf(it.name) != null }) {
            val best = ApkInstaller.pickApk(apks)
            if (best != null) {
                val abi = ApkInstaller.abiOf(best.name)
                cpuReason = when (abi) {
                    "arm64-v8a", "x86_64" -> "Best for this device (64-bit)"
                    null -> "Works on any device"
                    else -> "Best for this device"
                }
                pool = apks.filter { ApkInstaller.abiOf(it.name) == abi }
                if (pool.size == 1) { pick = best; reason = cpuReason }
            }
        }
        // 2. Same variant as the installed one.
        if (pick == null) ApkInstaller.installedAsset(context, game.id)?.let { last ->
            val lastT = tokens(last) - shared
            val scored = distinct.map { (a, t) -> a to (t intersect lastT).size }.filter { it.second > 0 && fits[it.first] == true && it.first in pool }
            val best = scored.maxByOrNull { it.second }
            if (best != null && scored.count { it.second == best.second } == 1) {
                pick = best.first
                reason = "Matches the version you have"
            }
        }
        // 3. The phone's region, when the files are regional builds.
        if (pick == null) {
            val country = java.util.Locale.getDefault().country.uppercase()
            val mine = when {
                country in setOf("US", "CA", "MX", "BR") -> "us"
                country == "JP" -> "jp"
                country in setOf("GB", "IE", "FR", "DE", "ES", "IT", "NL", "BE", "PT", "SE", "NO", "DK", "FI", "PL", "AT", "CH", "AU", "NZ") -> "eu"
                else -> null
            }
            if (mine != null) distinct.firstOrNull { (a, t) -> regionOf(t) == mine && fits[a] == true && a in pool }?.let { (a, _) ->
                pick = a
                reason = "Matches your region"
            }
        }
        // Still open among several builds for this CPU: the first of them, for the CPU.
        if (pick == null && cpuReason != null) { pick = pool.first(); reason = cpuReason }
        return apks.map { a -> Option(a, a == pick, if (a == pick) reason else null, fits[a] != false) }
            .sortedWith(compareByDescending<Option> { it.recommended }.thenByDescending { it.fits })
    }
}
