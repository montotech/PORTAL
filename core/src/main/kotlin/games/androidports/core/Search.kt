package games.androidports.core

import java.text.Normalizer

/** Labels match the sort list on the website. */
enum class GameSort(val label: String, val defaultDescending: Boolean) {
    Popular("Downloaded", true),
    Recent("Added", true),
    Updated("Updated", true),
    Name("Alphabetical", false),
    Price("Price", false),
}

/** The website shows Windows, Mac and Linux as one "PC" platform in the app. */
const val PC_GROUP = "PC"
private val PC_PLATFORMS = setOf("PC (Microsoft Windows)", "Windows", "Mac", "Linux")

/** Platforms as shown in the app: PC / Mac / Linux collapse into a single "PC". */
fun Game.platformGroups(): List<String> = platforms.map { if (it in PC_PLATFORMS) PC_GROUP else it }.distinct()

/** Shorter display names, copied from the website's games browser. */
private val DISPLAY = mapOf(
    "PC (Microsoft Windows)" to "PC (Windows)",
    "Role-playing (RPG)" to "RPG",
    "Bird view / Isometric" to "Top-down / Isometric",
    "Hack and slash/Beat 'em up" to "Hack & Slash / Beat 'em up",
    "Turn-based strategy (TBS)" to "Turn-Based Strategy",
    "Real Time Strategy (RTS)" to "Real-Time Strategy",
)
fun prettyLabel(s: String): String = DISPLAY[s] ?: s

const val SYSTEM_READY_TO_RUN = "Ready To Run"

/** The systems a port's game files come from (the Softr "Game Files System" column). Empty when it isn't filled in. */
fun Game.systems(): List<String> = port.gameFilesSystem.filter { it.isNotBlank() }.distinct()

data class GameFilter(
    val query: String = "",
    /** Platform names as returned by platformGroups() ("PC" stands for Windows, Mac and Linux). Any match. */
    val platforms: Set<String> = emptySet(),
    /** Game Files System names (or "Ready To Run"). Any match. */
    val systems: Set<String> = emptySet(),
    /** A game must have every selected genre; every other group matches if any selected value matches. */
    val genres: Set<String> = emptySet(),
    val themes: Set<String> = emptySet(),
    val perspectives: Set<String> = emptySet(),
    val methods: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val controllers: Set<String> = emptySet(),
    val dualScreen: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val collection: String? = null,
    val readyToRunOnly: Boolean = false,
    /** Only ports that need the user's own game files (the "All Systems" tab). */
    val requiresFilesOnly: Boolean = false,
    /** "Show Paid Ports" off. */
    val freeOnly: Boolean = false,
    val includeDelisted: Boolean = false,
    val sort: GameSort = GameSort.Popular,
    /** Flips the natural direction of the chosen sort (see GameSort.defaultDescending). */
    val sortReversed: Boolean = false,
) {
    /**
     * How many filters are switched on (shown on the filter button). Search text, sort and the Games tab rail
     * (Ready To Run, All Systems, a single system) don't count: those are tabs, not filters.
     */
    fun activeCount(): Int =
        platforms.size + (if (systems.size > 1) systems.size else 0) + genres.size + themes.size + perspectives.size + methods.size + types.size +
            controllers.size + dualScreen.size + tags.size +
            (if (freeOnly) 1 else 0) + (if (collection != null) 1 else 0)

    /** Same search and sort, every filter cleared. */
    fun cleared(): GameFilter = GameFilter(query = query, sort = sort, sortReversed = sortReversed)

    fun descending(): Boolean = sort.defaultDescending != sortReversed
}

fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v

/** Lowercase + strip accents so "pokemon" finds "Pokémon". */
private val MARKS = Regex("\\p{M}+")
private val SPACES = Regex("\\s+")

fun foldForSearch(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** Search words from a query, folded the same way as the text they're matched against. */
fun searchTokens(query: String): List<String> = foldForSearch(query).split(SPACES).filter { it.isNotBlank() }

// Folded search text per catalog object, worked out once instead of on every keystroke. Keyed by identity: a new
// catalog brings new objects, and the cache empties itself if it grows past a few catalogs' worth.
private val foldCache = java.util.IdentityHashMap<Any, String>()

/** foldForSearch([text]) for [owner], cached. */
fun cachedFold(owner: Any, text: () -> String): String = synchronized(foldCache) {
    foldCache[owner] ?: foldForSearch(text()).also {
        if (foldCache.size > 6000) foldCache.clear()
        foldCache[owner] = it
    }
}

private fun anyOf(selected: Set<String>, have: Collection<String>) = selected.isEmpty() || have.any { it in selected }

fun List<Game>.filtered(f: GameFilter): List<Game> {
    val tokens = searchTokens(f.query)
    val matched = filter { g ->
        (f.includeDelisted || !g.flags.delisted) &&
            anyOf(f.platforms, g.platformGroups()) &&
            anyOf(f.systems, g.systems()) &&
            (f.genres.isEmpty() || g.genres.containsAll(f.genres)) &&
            anyOf(f.themes, g.themes) &&
            anyOf(f.perspectives, g.perspectives) &&
            anyOf(f.methods, g.port.methods) &&
            anyOf(f.types, listOfNotNull(g.port.type)) &&
            anyOf(f.controllers, g.port.controllerSupport) &&
            anyOf(f.dualScreen, listOfNotNull(g.port.dualScreen)) &&
            anyOf(f.tags, g.badges) &&
            (f.collection == null || f.collection in g.collections) &&
            (!f.readyToRunOnly || g.port.readyToRun == true) &&
            (!f.requiresFilesOnly || g.port.readyToRun == false) &&
            (!f.freeOnly || g.pricing.isFree) &&
            (tokens.isEmpty() || cachedFold(g) { g.name + " " + g.searchText }.let { hay -> tokens.all { it in hay } })
    }
    val asc = when (f.sort) {
        GameSort.Popular -> matched.sortedWith(compareBy<Game> { it.stats.popularity }.thenByDescending { it.name.lowercase() })
        GameSort.Recent -> matched.sortedWith(compareBy<Game> { it.dates.added ?: "" }.thenByDescending { it.name.lowercase() })
        GameSort.Updated -> matched.sortedWith(compareBy<Game> { it.dates.lastRelease ?: "" }.thenByDescending { it.name.lowercase() })
        GameSort.Name -> matched.sortedBy { it.name.lowercase() }
        GameSort.Price -> matched.sortedWith(compareBy<Game> { if (it.pricing.isFree) 0.0 else it.pricing.price }.thenBy { it.name.lowercase() })
    }
    return if (f.descending()) asc.reversed() else asc
}

/** Systems present in the catalog, most common first. */
fun List<Game>.systemCounts(): List<Pair<String, Int>> =
    filter { !it.flags.delisted }.flatMap { it.systems() }.groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

/** Distinct original platforms present in the catalog (PC grouped), most common first. */
fun List<Game>.platformCounts(): List<Pair<String, Int>> =
    flatMap { it.platformGroups() }.groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

/** Filter-menu options: every distinct value with its game count, most common first. */
fun List<Game>.optionCounts(values: (Game) -> Collection<String>): List<Pair<String, Int>> =
    filter { !it.flags.delisted }.flatMap(values).groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
