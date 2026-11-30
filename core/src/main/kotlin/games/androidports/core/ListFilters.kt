package games.androidports.core

private fun any(sel: Set<String>, have: Collection<String>) = sel.isEmpty() || have.any { it in sel }

// ---------------------------------------------------------------- Handhelds

enum class HandheldSort(val label: String, val defaultDescending: Boolean, val ascLabel: String, val descLabel: String) {
    Released("Released", true, "Oldest", "Newest"),
    Performance("Performance", true, "Lowest", "Highest"),
    Price("Price", false, "Lowest", "Highest"),
    Reports("Compatibility Reports", true, "Least", "Most"),
    Name("Alphabetical", false, "A -> Z", "Z -> A"),
}

const val FUNC_DUAL = "Dual Screen"
const val FUNC_VIDEO = "Video Out"
const val FUNC_COOLING = "Active Cooling"
val FUNCTIONALITY = listOf(FUNC_DUAL, FUNC_VIDEO, FUNC_COOLING)

fun Handheld.functionality(): Set<String> = buildSet {
    if (formFactor?.contains("dual", true) == true || features.any { it.contains("dual", true) }) add(FUNC_DUAL)
    if (videoOut == true) add(FUNC_VIDEO)
    if (activeCooling == true) add(FUNC_COOLING)
}

data class HandheldFilter(
    val query: String = "",
    val brands: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val formFactors: Set<String> = emptySet(),
    val sizes: Set<String> = emptySet(),
    val performance: Set<String> = emptySet(),
    val priceTiers: Set<String> = emptySet(),
    val chipMakers: Set<String> = emptySet(),
    val chipsets: Set<String> = emptySet(),
    val ram: Set<String> = emptySet(),
    val features: Set<String> = emptySet(),
    val controls: Set<String> = emptySet(),
    /** A device must have every selected item. */
    val functionality: Set<String> = emptySet(),
    val sort: HandheldSort = HandheldSort.Released,
    val sortReversed: Boolean = false,
) {
    fun activeCount(): Int =
        brands.size + types.size + formFactors.size + sizes.size + performance.size + priceTiers.size + chipMakers.size +
            chipsets.size + ram.size + features.size + controls.size + functionality.size
    fun cleared() = HandheldFilter(query = query, sort = sort, sortReversed = sortReversed)
    fun descending() = sort.defaultDescending != sortReversed
}

/** [reportCounts]: compatibility reports per handheld id, for the Compatibility Reports sort. */
fun List<Handheld>.filtered(f: HandheldFilter, reportCounts: Map<String, Int> = emptyMap()): List<Handheld> {
    val tokens = searchTokens(f.query)
    val matched = filter { h ->
        any(f.brands, listOfNotNull(h.company)) &&
            any(f.types, listOfNotNull(h.type)) &&
            any(f.formFactors, listOfNotNull(h.formFactor)) &&
            any(f.sizes, listOfNotNull(h.size)) &&
            any(f.performance, listOfNotNull(h.performance)) &&
            any(f.priceTiers, listOfNotNull(h.priceTier)) &&
            any(f.chipMakers, h.chipsets.mapNotNull { it.manufacturer }) &&
            any(f.chipsets, h.chipsets.mapNotNull { it.name }) &&
            any(f.ram, h.ram) &&
            any(f.features, h.features) &&
            any(f.controls, h.controls) &&
            h.functionality().containsAll(f.functionality) &&
            (tokens.isEmpty() || cachedFold(h) {
                listOfNotNull(h.name, h.company, h.model).joinToString(" ") + " " + h.chipsets.joinToString(" ") { it.name ?: "" }
            }.let { hay -> tokens.all { it in hay } })
    }
    val asc = when (f.sort) {
        HandheldSort.Performance -> matched.sortedWith(compareBy<Handheld> { it.performanceScore ?: -1.0 }.thenByDescending { it.name.lowercase() })
        HandheldSort.Price -> matched.sortedWith(compareBy<Handheld> { it.price ?: Double.MAX_VALUE }.thenBy { it.name.lowercase() })
        HandheldSort.Released -> matched.sortedWith(compareBy<Handheld> { it.released ?: "" }.thenByDescending { it.name.lowercase() })
        HandheldSort.Name -> matched.sortedBy { it.name.lowercase() }
        // Fewest first (reversed for Highest); ties by name, A to Z either way round.
        HandheldSort.Reports -> matched.sortedWith(compareBy<Handheld> { reportCounts[it.id] ?: 0 }.thenByDescending { it.name.lowercase() })
    }
    return if (f.descending()) asc.reversed() else asc
}

/** Reports whose device is this handheld (by record id, falling back to the exact name). */
fun Catalog.reportsForDevice(h: Handheld): List<Report> =
    reports.filter { it.deviceId == h.id || (it.deviceId == null && it.deviceName.equals(h.name, ignoreCase = true)) }

/** Tier names ordered by the average price of the devices in them (low to high); unpriced tiers go last. */
fun List<Handheld>.priceTiersLowToHigh(): List<String> =
    filter { it.priceTier != null }.groupBy { it.priceTier!! }
        .mapValues { (_, hs) -> hs.mapNotNull { it.price }.average().let { if (it.isNaN()) Double.MAX_VALUE else it } }
        .entries.sortedBy { it.value }.map { it.key }

/** Performance tiers ordered by the average performance score (low to high). */
fun List<Handheld>.performanceLowToHigh(): List<String> =
    filter { it.performance != null }.groupBy { it.performance!! }
        .mapValues { (_, hs) -> hs.mapNotNull { it.performanceScore }.average().let { if (it.isNaN()) Double.MAX_VALUE else it } }
        .entries.sortedBy { it.value }.map { it.key }

// ---------------------------------------------------------------- Compatibility

enum class CompatSort(val label: String, val defaultDescending: Boolean) {
    Newest("Newest", true),
    Rating("Rating", true),
    Game("Game", false),
}

private val RATING_ORDER = listOf("Unplayable", "Poor", "Playable", "Good", "Great", "Perfect")
fun ratingRank(r: String) = RATING_ORDER.indexOf(r)

/**
 * Score for the Best Compatibility rail: balances how well a game runs with how many reports back that up.
 * Each report counts 0 (Unplayable) .. 1 (Perfect); the average is pulled toward 0.5 by two imaginary middling
 * reports, so one Perfect report can't outrank five Great ones, and a small bonus grows with the report count.
 */
fun compatScore(ratings: List<String>): Double {
    if (ratings.isEmpty()) return 0.0
    val top = (RATING_ORDER.size - 1).toDouble()
    val sum = ratings.sumOf { ratingRank(it).coerceAtLeast(0) / top }
    val shrunk = (sum + 1.0) / (ratings.size + 2.0)
    return shrunk * (1.0 + 0.1 * kotlin.math.ln(ratings.size.toDouble()))
}

/** Games with at least one report, best [compatScore] first. Never includes a game with no reports. */
fun Catalog.bestCompatibility(limit: Int = 14): List<Game> {
    val byGame = reports.groupBy { it.gameId }
    return games.filter { !it.flags.delisted && byGame[it.id].orEmpty().isNotEmpty() }
        .sortedByDescending { g -> compatScore(byGame[g.id].orEmpty().map { it.rating }) }
        .take(limit)
}

/** What the app knows about the phone/handheld it is running on, used by "Matches my device". */
data class DeviceMatch(val processorKeys: List<String> = emptyList(), val ram: String? = null) {
    val known: Boolean get() = processorKeys.isNotEmpty() || ram != null
}

data class CompatFilter(
    val query: String = "",
    val ratings: Set<String> = emptySet(),
    val devices: Set<String> = emptySet(),
    val rams: Set<String> = emptySet(),
    /** Only reports from a similar processor and RAM size to this device. */
    val matchMyDevice: Boolean = false,
    val sort: CompatSort = CompatSort.Newest,
    val sortReversed: Boolean = false,
) {
    fun activeCount() = ratings.size + devices.size + rams.size + (if (matchMyDevice) 1 else 0)
    fun cleared() = CompatFilter(query = query, sort = sort, sortReversed = sortReversed)
    fun descending() = sort.defaultDescending != sortReversed
}

private fun Report.matches(d: DeviceMatch): Boolean {
    val procOk = d.processorKeys.isEmpty() || processor?.let { p ->
        val rp = foldForSearch(p)
        d.processorKeys.any { k -> k.isNotBlank() && (rp.contains(k) || k.contains(rp)) }
    } == true
    val ramOk = d.ram == null || ram == d.ram
    return procOk && ramOk
}

fun List<Report>.filtered(f: CompatFilter, catalog: Catalog, device: DeviceMatch = DeviceMatch()): List<Report> {
    val tokens = searchTokens(f.query)
    val matched = filter { r ->
        any(f.ratings, listOf(r.rating)) &&
            any(f.devices, listOfNotNull(r.deviceName)) &&
            any(f.rams, listOfNotNull(r.ram)) &&
            (!f.matchMyDevice || !device.known || r.matches(device)) &&
            (tokens.isEmpty() || cachedFold(r) { (catalog.game(r.gameId)?.name ?: "") + " " + (r.deviceName ?: "") + " " + (r.processor ?: "") }
                .let { hay -> tokens.all { it in hay } })
    }
    val asc = when (f.sort) {
        CompatSort.Newest -> matched.sortedBy { it.submitted ?: "" }
        CompatSort.Rating -> matched.sortedWith(compareBy<Report> { ratingRank(it.rating) }.thenBy { it.submitted ?: "" })
        CompatSort.Game -> matched.sortedBy { (catalog.game(it.gameId)?.name ?: "").lowercase() }
    }
    return if (f.descending()) asc.reversed() else asc
}

/** Distinct non-blank values, most common first. */
fun <T> List<T>.countValues(values: (T) -> Collection<String>): List<Pair<String, Int>> =
    flatMap(values).filter { it.isNotBlank() }.groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

// ---------------------------------------------------------------- Consoles

data class PlatformFacts(val company: String, val year: Int, val blurb: String)

private val FACTS: List<Pair<String, PlatformFacts>> = listOf(
    "new nintendo 3ds" to PlatformFacts("Nintendo", 2014, "A faster 3DS revision with a second analog nub and better 3D tracking."),
    "nintendo 3ds" to PlatformFacts("Nintendo", 2011, "Nintendo's glasses-free stereoscopic 3D handheld with a dual-screen design."),
    "nintendo ds" to PlatformFacts("Nintendo", 2004, "A dual-screen handheld with a touchscreen that defined a generation of portable play."),
    "game boy advance" to PlatformFacts("Nintendo", 2001, "A 32-bit handheld with a landscape screen and a huge library of arcade and RPG classics."),
    "game boy color" to PlatformFacts("Nintendo", 1998, "The color follow-up to the Game Boy, backward compatible with the original library."),
    "game boy" to PlatformFacts("Nintendo", 1989, "The portable that put Tetris and Pokémon in everyone's pocket."),
    "wii u" to PlatformFacts("Nintendo", 2012, "Nintendo's HD console built around the GamePad's second screen."),
    "wii" to PlatformFacts("Nintendo", 2006, "A motion-controlled console that brought casual and family play to the living room."),
    "gamecube" to PlatformFacts("Nintendo", 2001, "A compact disc-based console remembered for Metroid Prime, Wind Waker and Melee."),
    "nintendo 64" to PlatformFacts("Nintendo", 1996, "Nintendo's first 3D console, with the analog stick and cartridge-era classics."),
    "super nintendo" to PlatformFacts("Nintendo", 1990, "A 16-bit console with a legendary library of platformers and RPGs."),
    "nintendo entertainment" to PlatformFacts("Nintendo", 1983, "The 8-bit console that revived the home video game market."),
    "switch" to PlatformFacts("Nintendo", 2017, "A hybrid console that works docked or handheld."),
    "playstation portable" to PlatformFacts("Sony", 2004, "Sony's widescreen handheld with near-console-quality games."),
    "playstation vita" to PlatformFacts("Sony", 2011, "A powerful handheld with OLED screen, dual sticks and touch controls."),
    "playstation 5" to PlatformFacts("Sony", 2020, "Sony's ninth-generation console with an ultra-fast SSD."),
    "playstation 4" to PlatformFacts("Sony", 2013, "A hugely popular eighth-generation console."),
    "playstation 3" to PlatformFacts("Sony", 2006, "A powerful Cell-based console with Blu-ray built in."),
    "playstation 2" to PlatformFacts("Sony", 2000, "The best-selling console of all time, with a library of thousands of games."),
    "playstation" to PlatformFacts("Sony", 1994, "Sony's first console, which brought 3D and CD-based games to the mainstream."),
    "xbox 360" to PlatformFacts("Microsoft", 2005, "Microsoft's HD console that popularized online play and achievements."),
    "xbox one" to PlatformFacts("Microsoft", 2013, "Microsoft's eighth-generation console."),
    "xbox" to PlatformFacts("Microsoft", 2001, "Microsoft's first console, with a built-in hard drive and Xbox Live."),
    "dreamcast" to PlatformFacts("Sega", 1998, "Sega's last console, ahead of its time with online play and arcade-quality ports."),
    "saturn" to PlatformFacts("Sega", 1994, "A 32-bit console with a loyal following and a strong 2D library."),
    "genesis" to PlatformFacts("Sega", 1988, "Sega's 16-bit console, home of Sonic and a fast arcade-style library."),
    "mega drive" to PlatformFacts("Sega", 1988, "Sega's 16-bit console, home of Sonic and a fast arcade-style library."),
    "master system" to PlatformFacts("Sega", 1985, "Sega's 8-bit console, a rival to the NES."),
    "game gear" to PlatformFacts("Sega", 1990, "Sega's color handheld, a rival to the original Game Boy."),
    "neo geo" to PlatformFacts("SNK", 1990, "An arcade-grade console famous for fighting games."),
    "atari 2600" to PlatformFacts("Atari", 1977, "The console that started the home video game era."),
    "msx" to PlatformFacts("Microsoft / ASCII", 1983, "A home computer standard popular in Japan and Europe."),
    "dos" to PlatformFacts("Microsoft", 1981, "The classic PC operating system behind a golden age of PC games."),
    "arcade" to PlatformFacts("Various", 1971, "Coin-operated cabinets where many of gaming's biggest hits began."),
    PC_GROUP.lowercase() to PlatformFacts("Various", 1981, "Windows, Mac and Linux games, grouped together."),
)

/** Company, first-release year and a short blurb for a platform label, when we know it. */
fun platformFacts(label: String): PlatformFacts? {
    val l = label.lowercase()
    if (l == PC_GROUP.lowercase() || l.contains("microsoft windows")) return FACTS.last().second
    return FACTS.firstOrNull { (k, _) -> k != PC_GROUP.lowercase() && l.contains(k) }?.second
}

/** Screen sizes from smallest to largest ("5.5\"", "7 inch", "6.8-inch"...). Unparseable ones go last. */
fun List<String>.sortedBySize(): List<String> {
    val num = Regex("(\\d+(?:\\.\\d+)?)")
    return sortedWith(compareBy<String> { num.find(it)?.value?.toDoubleOrNull() ?: Double.MAX_VALUE }.thenBy { it })
}
