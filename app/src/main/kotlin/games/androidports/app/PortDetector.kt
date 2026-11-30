package games.androidports.app

import android.content.Context
import games.androidports.core.Catalog
import games.androidports.core.Game
import games.androidports.core.foldForSearch
import games.androidports.app.ui.appsFrom
import games.androidports.app.ui.launchStamp
import games.androidports.app.ui.launcherInfos

/** A port the app thinks is installed. [byId] = found by its app id (certain); otherwise matched by name (worth confirming). */
data class DetectedPort(val packageName: String, val byId: Boolean)

/**
 * Works out which catalog ports are installed, without the user linking them by hand:
 *  1. App ids from the port's links: an Obtainium link's "id", or a Play Store link's ?id=. If that app is installed, it's the port.
 *  2. Otherwise, an installed app whose name clearly matches the game (e.g. "Echoes Unbound" for
 *     "Metroid Prime 2: Echoes (Echoes Unbound)"). Only an unambiguous match counts, and the game page asks to confirm it.
 * [rejected] holds "gameId|package" pairs the user said were wrong.
 */
object PortDetector {
    private val ID_IN_OBTAINIUM = Regex("\"id\"\\s*:\\s*\"([A-Za-z0-9_.]+)\"")
    private val ID_IN_PLAY = Regex("[?&]id=([A-Za-z0-9_.]+)")
    private val NON_ALNUM = Regex("[^a-z0-9]+")
    private val IN_BRACKETS = Regex("\\(([^)]+)\\)")
    private val BRACKETED = Regex("\\([^)]*\\)")

    /** What the last scan was for and what it found: an identical question gets the same answer without rescanning. */
    private class Memo(val catalog: Catalog, val rejected: Set<String>, val apps: Set<Pair<String, Long>>, val result: Map<String, DetectedPort>)
    @Volatile private var memo: Memo? = null

    fun appIds(g: Game): List<String> = buildList {
        // The port's exact app id from the catalog (learned from installs through PORTAL, or set by hand): certain.
        g.packageName?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        g.links.obtainium?.let { link ->
            val decoded = runCatching { java.net.URLDecoder.decode(link, "UTF-8") }.getOrDefault(link)
            ID_IN_OBTAINIUM.find(decoded)?.groupValues?.get(1)?.let(::add)
        }
        listOfNotNull(g.links.source, g.links.download).filter { it.contains("play.google.com", true) }
            .forEach { url -> ID_IN_PLAY.find(url)?.groupValues?.get(1)?.let(::add) }
    }.distinct()

    private fun norm(s: String) = foldForSearch(s).replace(NON_ALNUM, "")

    /**
     * Names a port's app is likely to be called. A port with its own name (the part in brackets, e.g. "2Ship2Harkinian")
     * is matched only by that name: matching it by the game's name too ("Majora's Mask") claimed other ports and
     * versions of the same game. The game's name is used only for a port with no name of its own, and only when it's
     * the catalog's only port of that game ([sharedBase]).
     */
    private fun nameCandidates(g: Game, sharedBase: Set<String>): List<String> {
        val inBrackets = IN_BRACKETS.findAll(g.name).map { it.groupValues[1] }.toList()
        val own = inBrackets.map(::norm).filter { it.length >= 6 }
        if (own.isNotEmpty()) return own.distinct()
        val base = norm(g.name.replace(BRACKETED, "").trim())
        return if (base.length >= 6 && base !in sharedBase) listOf(base) else emptyList()
    }

    private fun baseOf(g: Game) = norm(g.name.replace(BRACKETED, "").trim())

    /** The app store an app came from (null when unknown or installed by hand). */
    private fun installerOf(context: Context, pkg: String): String? = runCatching {
        val pm = context.packageManager
        if (android.os.Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(pkg)
    }.getOrNull()

    private val STORES = setOf("com.android.vending", "com.amazon.venezia", "com.huawei.appmarket", "com.sec.android.app.samsungapps")

    fun detect(context: Context, catalog: Catalog, rejected: Set<String>): Map<String, DetectedPort> {
        val infos = runCatching { context.launcherInfos() }.getOrDefault(emptyList())
        if (infos.isEmpty()) return emptyMap()
        // The app comes back to the front after every game, and nearly always nothing was installed or removed: if the
        // catalog, the rejected matches and the set of installed apps (and when each was last updated) are all the same
        // as last time, the answer is too.
        val appSet = infos.mapTo(HashSet()) { it.activityInfo.packageName to launchStamp(it) }
        memo?.takeIf { it.catalog === catalog && it.rejected == rejected && it.apps == appSet }?.let { return it.result }
        return scan(context, catalog, rejected, infos).also { memo = Memo(catalog, rejected, appSet, it) }
    }

    private fun scan(context: Context, catalog: Catalog, rejected: Set<String>, infos: List<android.content.pm.ResolveInfo>): Map<String, DetectedPort> {
        val apps = context.appsFrom(infos)
        if (apps.isEmpty()) return emptyMap()
        val installed = apps.map { it.packageName }.toSet()
        val out = HashMap<String, DetectedPort>()
        val takenPackages = HashSet<String>()

        // 1. Certain: app ids from links.
        for (g in catalog.games) {
            val pkg = appIds(g).firstOrNull { it in installed } ?: continue
            if ("${g.id}|$pkg" in rejected) continue
            out[g.id] = DetectedPort(pkg, byId = true)
            takenPackages += pkg
        }

        // 2. Likely: an unambiguous name match.
        // Games with more than one port in the catalog: their game's name alone can't say which port it is.
        val sharedBase = catalog.games.groupingBy(::baseOf).eachCount().filterValues { it > 1 }.keys
        // Every app id the catalog knows for a port: such an app is that port, never another one by name.
        val knownIds = catalog.games.flatMapTo(HashSet()) { appIds(it) }
        // Apps from an app store (e.g. the official Hollow Knight from Google Play) aren't fan ports, unless the port
        // itself is on that store (then it's found by its id above).
        val labels = apps.filter { it.packageName !in takenPackages && it.packageName !in knownIds && installerOf(context, it.packageName) !in STORES }
            .map { it to norm(it.label) }.filter { it.second.length >= 4 }
        val claims = HashMap<String, MutableList<Pair<String, Int>>>() // package -> (gameId, match strength)
        for (g in catalog.games) {
            if (g.id in out) continue
            val cands = nameCandidates(g, sharedBase)
            if (cands.isEmpty()) continue
            val hits = labels.mapNotNull { (app, label) ->
                val strength = cands.maxOfOrNull { c ->
                    when {
                        label == c -> 3
                        label.length >= 6 && (c.startsWith(label) || label.startsWith(c)) -> 2
                        else -> 0
                    }
                } ?: 0
                if (strength > 0) app.packageName to strength else null
            }
            val best = hits.maxOfOrNull { it.second } ?: continue
            val top = hits.filter { it.second == best }
            if (top.size != 1) continue // more than one app could be it: don't guess
            val pkg = top.first().first
            if ("${g.id}|$pkg" in rejected) continue
            claims.getOrPut(pkg) { mutableListOf() } += g.id to best
        }
        for ((pkg, games) in claims) {
            val best = games.maxOf { it.second }
            val top = games.filter { it.second == best }
            if (top.size == 1) out[top.first().first] = DetectedPort(pkg, byId = false)
        }
        return out
    }
}
