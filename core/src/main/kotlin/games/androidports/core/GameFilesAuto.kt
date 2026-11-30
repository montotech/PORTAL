package games.androidports.core

/*
 * The game files wizard for every port, and finding ports from the player's game files.
 *
 * Ports with an approved recipe use it. The rest get one made here from the port's "Game Files System" (which
 * file types that console's games come as), matching only files or folders named after the game.
 */

/**
 * Whether this port runs from the player's own copy of the game. A port marked Ready To Run never does, even if it has a
 * recipe or "requires" entries left over in the catalog, so it never shows the game files wizard.
 */
fun Game.needsGameFiles(): Boolean =
    port.readyToRun != true &&
        (gameFiles != null || port.readyToRun == false || port.requiresGameFiles.isNotEmpty() || port.gameFilesSystem.any { it.isNotBlank() })

/** The port's approved recipe, or one made from its game files system. */
fun Game.filesRecipe(): GameFilesRecipe = gameFiles ?: genericRecipe(this)

/** File types per "Game Files System" (Softr labels). Empty = any file or folder (PC and other computer games). */
private val SYSTEM_FILES: Map<String, Pair<String, List<String>>> = mapOf(
    "Arcade" to ("file" to listOf("zip", "7z", "chd")),
    "Game Boy" to ("file" to listOf("gb", "zip")),
    "Game Boy Color" to ("file" to listOf("gbc", "gb", "zip")),
    "Game Boy Advance" to ("file" to listOf("gba", "zip")),
    "Nintendo DS" to ("file" to listOf("nds", "zip")),
    "Nintendo 3DS" to ("file" to listOf("3ds", "cci", "cia", "cxi", "z3ds")),
    "Nintendo 64" to ("file" to listOf("z64", "n64", "v64", "zip")),
    "Nintendo Entertainment System" to ("file" to listOf("nes", "zip")),
    "Super Nintendo Entertainment System" to ("file" to listOf("sfc", "smc", "zip")),
    "Nintendo GameCube" to ("file" to listOf("iso", "rvz", "gcm", "ciso", "gcz")),
    "Wii" to ("file" to listOf("iso", "rvz", "wbfs", "wia", "gcz")),
    "Wii U" to ("any" to listOf("wua", "wud", "wux", "rpx")),
    "Nintendo Switch" to ("file" to listOf("nsp", "xci", "nsz", "xcz")),
    "PlayStation" to ("file" to listOf("bin", "cue", "iso", "chd", "img", "pbp")),
    "PlayStation 2" to ("file" to listOf("iso", "chd", "bin", "cso")),
    "PlayStation 3" to ("any" to listOf("iso", "pkg")),
    "PlayStation 4" to ("any" to listOf("pkg")),
    "PlayStation Portable" to ("file" to listOf("iso", "cso", "pbp", "chd")),
    "PlayStation Vita" to ("any" to listOf("vpk", "zip")),
    "Xbox" to ("file" to listOf("iso", "xiso")),
    "Xbox 360" to ("any" to listOf("iso", "xex", "zar")),
)

/** A wizard for a port without an approved recipe: one file (or folder) named after the game. */
fun genericRecipe(game: Game): GameFilesRecipe {
    val system = game.port.gameFilesSystem.firstOrNull { it.isNotBlank() }
    val (kind, exts) = system?.let { SYSTEM_FILES[it] } ?: ("any" to emptyList())
    val label = "Your copy of ${game.name}" + (system?.let { " ($it)" } ?: "")
    return GameFilesRecipe(
        files = listOf(RequiredFile(id = "game", label = label, kind = kind, extensions = exts, nameMustFit = true)),
        delivery = FileDelivery(mode = "picker", keepInPlace = false),
    )
}

/** Words that say nothing about which game a file is (regions, revisions, discs, platforms, filler). */
private val NOISE = setOf(
    "THE", "OF", "AND", "A", "AN", "USA", "US", "EUR", "EUROPE", "JPN", "JAPAN", "WORLD", "EN", "FR", "DE", "ES", "IT",
    "REV", "DISC", "DISK", "CD", "VERSION", "EDITION", "GAME", "GAMES", "ROM", "ISO", "PC", "STEAM", "GOG", "FILES",
    "DATA", "PROPER", "NTSC", "PAL", "MULTI", "BETA", "DEMO", "LINUX", "WINDOWS", "WIN", "ANDROID", "PORT",
)
private val ROMAN = mapOf("II" to "2", "III" to "3", "IV" to "4", "V" to "5", "VI" to "6", "VII" to "7", "VIII" to "8", "IX" to "9", "X" to "10")

/**
 * Significant words of a name: bracketed tags ("(USA)", "[!]") and version numbers ("v1.4") removed, accents
 * dropped, Roman numerals as digits ("VII" -> "7").
 */
internal fun gameWords(name: String): List<String> {
    val n = name.replace(Regex("[(\\[{][^)\\]}]*[)\\]}]"), " ")
        .replace(Regex("(?i)\\bv?\\d+(\\.\\d+)+\\b|\\bv\\d+\\b"), " ")
    return java.text.Normalizer.normalize(n, java.text.Normalizer.Form.NFD).uppercase()
        .replace(Regex("\\p{M}+"), "").replace("&", " AND ").replace("'", "").replace("\u2019", "")
        .split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() && it !in NOISE }.map { ROMAN[it] ?: it }
}

/**
 * A name (a file without its extension, or a folder) that fits the game [gameName]. Sequels never mix: the numbers
 * in both must be the same ("Halo 3" isn't "Halo 2", "Half-Life 2" isn't "Half-Life").
 */
fun nameFitsGame(name: String, gameName: String): Boolean = wordsFit(gameWords(name), gameWords(gameName))

internal fun wordsFit(f: List<String>, g: List<String>): Boolean {
    if (f.isEmpty() || g.isEmpty()) return false
    if (f.filter { w -> w.all(Char::isDigit) }.toSet() != g.filter { w -> w.all(Char::isDigit) }.toSet()) return false
    if (f == g) return true
    // Short names ("Mario", "Mask") must match the game exactly.
    if (f.joinToString("").length < 6) return false
    // The end of the game's name, without the series ("Majora's Mask" for "The Legend of Zelda: Majora's Mask").
    if (f.size < g.size && g.subList(g.size - f.size, g.size) == f) return true
    // The game's name and then more ("Celeste Linux build").
    if (f.size > g.size && f.subList(0, g.size) == g && g.joinToString("").length >= 6) return true
    // Most of the game's words, ending the same way ("Zelda Majoras Mask"; not "Hollow Knight" for Silksong).
    val gs = g.toSet()
    return f.size >= 2 && f.all { it in gs } && f.last() == g.last() && f.size * 3 >= g.size * 2
}

/** Whether a file or one of the folders it sits in is named after the game. */
fun fitsGame(f: LocalFile, gameName: String): Boolean {
    if (gameName.isBlank()) return true
    val g = gameWords(gameName)
    return candidateNames(f).any { wordsFit(gameWords(it), g) }
}

/** The names that can say which game a file is: its own (without the extension), then the two folders above it. */
private fun candidateNames(f: LocalFile): List<String> =
    listOf(if (f.isDir) f.name else f.name.substringBeforeLast('.')) + f.path.split('/').dropLast(1).takeLast(2)

/** A port found from the player's game files: [file] is the best match for its main file; [sure]: an approved recipe. */
data class FoundPort(val game: Game, val file: LocalFile, val sure: Boolean)

/**
 * Ports whose game the player has, from the game files folder alone (names and folder layout, nothing is read from
 * the files, so it's quick even with thousands of them). Every file a port needs must have a candidate of the right
 * kind, and the main one must be named as the recipe asks (exact file name, title ID) or after the game. Delisted
 * ports are left out.
 */
fun findPortsFromFiles(games: List<Game>, files: List<LocalFile>): List<FoundPort> {
    if (files.isEmpty()) return emptyList()
    val byExt = HashMap<String, MutableList<LocalFile>>()
    for (f in files) if (!f.isDir) byExt.getOrPut(f.name.substringAfterLast('.', "").lowercase()) { ArrayList() } += f
    val dirs = files.filter { it.isDir }
    // Each file's words, worked out once (the same files are compared with hundreds of games).
    val words = HashMap<String, List<List<String>>>()
    fun wordsOf(f: LocalFile) = words.getOrPut(f.path) { candidateNames(f).map(::gameWords) }
    fun pool(need: RequiredFile): List<LocalFile> {
        val exts = need.extensions.map { it.trim().removePrefix(".").lowercase() }.filter { it.isNotEmpty() }
        val names = need.names + listOfNotNull(need.fileName)
        return when {
            need.kind == "folder" -> dirs
            exts.isEmpty() && names.isEmpty() -> if (need.kind == "any") dirs else emptyList()
            else -> (exts.flatMap { byExt[it].orEmpty() } +
                names.flatMap { n -> byExt[n.substringAfterLast('.', "").lowercase()].orEmpty().filter { it.name.equals(n, true) } } +
                (if (need.kind == "any") dirs else emptyList())).distinct()
        }
    }
    val out = ArrayList<FoundPort>()
    for (g in games) {
        if (g.flags.delisted || !g.needsGameFiles()) continue
        val recipe = g.filesRecipe()
        val required = recipe.files.filter { !it.optional }
        if (required.isEmpty()) continue
        val gw = gameWords(g.name)
        var main: LocalFile? = null
        var named = false
        for (need in required) {
            val names = need.names + listOfNotNull(need.fileName)
            val cands = pool(need).filter { looksRightQuick(need, it) }
            val exact = cands.firstOrNull { c -> names.any { it.equals(c.name, true) } || need.titleIds.any { c.path.contains(it, true) } }
            val fitting = cands.filter { c -> wordsOf(c).any { wordsFit(it, gw) } }.minByOrNull { c -> c.path.count { it == '/' } }
            val pick = exact ?: fitting ?: if (!need.nameMustFit && need.children.isNotEmpty()) cands.firstOrNull() else null
            if (pick == null) { main = null; break }
            if (main == null) main = pick
            if (exact != null || fitting != null) named = true
        }
        if (main != null && named) out += FoundPort(g, main, sure = g.gameFiles != null)
    }
    return out
}

/** [looksRight] without size limits or reading anything. */
private fun looksRightQuick(need: RequiredFile, f: LocalFile): Boolean {
    if (need.kind == "folder") {
        if (!f.isDir) return false
        if (need.children.isEmpty()) return true
        val inside = f.children.map { it.lowercase() }.toSet()
        return need.children.all { it.lowercase() in inside }
    }
    if (need.kind == "any") return f.isDir || need.extensions.isNotEmpty()
    return !f.isDir
}
