package games.androidports.core

/**
 * Matching for the game files wizard: given the files in the player's game files folder and a port's recipe, find
 * the right file for each thing the port needs and say how sure we are. Pure logic; reading bytes and hashing is
 * done by the app through [FileProbe].
 */

/** One entry from the player's folder. [path] is relative to that folder, with '/' separators. */
data class LocalFile(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long = 0,
    /** For folders: the names of what's directly inside. */
    val children: Set<String> = emptySet(),
)

enum class MatchState {
    /** Fingerprint or disc ID confirms it's the right version. */
    Verified,
    /** Strong hint (exact file name or title ID in the name), not checked byte for byte. */
    Likely,
    /** The right kind of file, but nothing to confirm the version. */
    Found,
    /** Looks like the right kind of file but its fingerprint or disc ID doesn't match. */
    WrongVersion,
    /** The right kind of file, but its header says it's a different game (e.g. another DS game). */
    WrongGame,
    /**
     * The port only takes known dumps, and this file could be one but isn't checked yet: too big to fingerprint by
     * itself (the player taps "Check fingerprint") or compressed, so it can never be checked. Not counted as ready.
     */
    Unconfirmed,
    Missing,
}

/**
 * [canFingerprint]: the file could be confirmed by its fingerprint, but that wasn't done yet because it's big (a disc
 * image takes a while); the app offers a "Check fingerprint" button for it.
 */
data class FileCheck(
    val need: RequiredFile,
    val state: MatchState,
    val file: LocalFile?,
    val detail: String? = null,
    val canFingerprint: Boolean = false,
)

/** A file's fingerprints, lower-case hex. [noHeader]: the same without a copier/emulator header (NES, SNES dumps). */
data class FileHashes(val md5: String?, val sha1: String?, val sha256: String?, val noHeader: FileHashes? = null)

/** Reads from the player's files. Hashing may be slow (a disc image); results should be cached. */
interface FileProbe {
    /** MD5, SHA-1 and SHA-256 in one read of the file (null if it can't be read). */
    fun hashes(file: LocalFile): FileHashes?
    fun header(file: LocalFile, offset: Long, length: Int): ByteArray?
    /** Whether hashing [file] is fine right now: it's small, already cached, or the player asked for it. */
    fun canHash(file: LocalFile): Boolean = true
}

/** Disc and ROM formats that are compressed or converted, so they never match a published fingerprint. */
private val PACKED_EXT = setOf("rvz", "wbfs", "wia", "gcz", "ciso", "cso", "chd", "nsz", "xcz", "zip", "7z", "rar", "z3ds", "zst")

private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

/** Every exact name the recipe accepts ([RequiredFile.names] plus [RequiredFile.fileName]). */
private fun namesOf(need: RequiredFile): List<String> = need.names + listOfNotNull(need.fileName?.takeIf { it.isNotBlank() })

/**
 * Formats of the same thing: a recipe that names one accepts them all (an N64 ROM in any byte order; a GameCube / Wii
 * disc as a plain image or any of the compressed formats Dolphin makes).
 */
private val FORMAT_FAMILIES = listOf(
    setOf("z64", "n64", "v64"),
    setOf("iso", "gcm", "rvz", "wbfs", "wia", "gcz", "ciso", "nkit"),
)

/** The recipe's extensions, without dots, lower case, widened to their whole format family. */
private fun extsOf(need: RequiredFile): Set<String> {
    val base = need.extensions.map { it.trim().removePrefix(".").lowercase() }.filter { it.isNotEmpty() }.toSet()
    return base + FORMAT_FAMILIES.filter { fam -> fam.any { it in base } }.flatten()
}

private fun looksRight(need: RequiredFile, f: LocalFile): Boolean {
    if (need.kind == "any") return f.isDir || (extsOf(need).isNotEmpty() && ext(f.name) in extsOf(need))
    val wantDir = need.kind == "folder"
    if (f.isDir != wantDir) return false
    // Size limits only for plain files: a compressed disc (.rvz) is far smaller than the disc it holds.
    if (!wantDir && ext(f.name) !in PACKED_EXT) {
        need.minBytes?.let { if (f.size < it) return false }
        need.maxBytes?.let { if (f.size > it) return false }
    }
    val names = namesOf(need)
    val exts = extsOf(need)
    val byName = names.any { it.equals(f.name, ignoreCase = true) }
    val byExt = !wantDir && exts.isNotEmpty() && ext(f.name) in exts
    if (wantDir) {
        if (need.children.isEmpty()) return byName
        val inside = f.children.map { it.lowercase() }.toSet()
        return need.children.all { it.lowercase() in inside }
    }
    return when {
        names.isNotEmpty() && exts.isEmpty() -> byName
        else -> byName || byExt
    }
}

/** Higher is a better guess before any bytes are read. [about]: the recipe's label and the game's name. */
private fun hintScore(need: RequiredFile, f: LocalFile, about: String = need.label): Int {
    var s = 0
    if (namesOf(need).any { it.equals(f.name, ignoreCase = true) }) s += 4
    if (need.titleIds.any { f.path.contains(it, ignoreCase = true) }) s += 3
    // A file named after the game ("Twilight Princess (USA).rvz") beats one that isn't.
    if (need.kind != "folder" && romTitleFits(f.name.substringBeforeLast('.'), about) == true) s += 2
    if (need.kind == "folder") s += f.children.size.coerceAtMost(3)
    return s
}

/**
 * Where a GameCube / Wii disc's header (its 6-letter ID, e.g. G8ME01) sits in each disc image format: at the start of
 * a plain image, after the WBFS block header, inside the RVZ / WIA file header (a copy of the disc header), and after
 * a CISO block map.
 */
private val DISC_HEADER_AT = mapOf("iso" to 0L, "gcm" to 0L, "wbfs" to 0x200L, "rvz" to 0x58L, "wia" to 0x58L, "ciso" to 0x8000L)

/** True when [h] (a disc header, at least 0x20 bytes) carries the GameCube or Wii magic word. */
private fun nintendoDisc(h: ByteArray): Boolean {
    fun word(at: Int) = ((h[at].toInt() and 0xFF) shl 24) or ((h[at + 1].toInt() and 0xFF) shl 16) or ((h[at + 2].toInt() and 0xFF) shl 8) or (h[at + 3].toInt() and 0xFF)
    return h.size >= 0x20 && (word(0x18) == 0x5D1C9EA3 || word(0x1C) == 0xC2339F3D.toInt())
}

/** What a cartridge ROM's header says it is: its internal title and game code (either may be blank). */
data class RomId(val title: String, val code: String)

private val CART_EXT = setOf("nds", "dsi", "gba", "gbc", "gb", "z64", "n64", "v64")

/** Reads the internal title and game code from a DS, GBA, N64 or Game Boy ROM header; null for other files. */
fun readRomId(f: LocalFile, probe: FileProbe): RomId? {
    fun ascii(b: ByteArray, from: Int, len: Int): String = buildString {
        for (i in from until minOf(from + len, b.size)) { val v = b[i].toInt() and 0xFF; append(if (v in 0x20..0x7E) v.toChar() else ' ') }
    }.trim()
    return when (ext(f.name)) {
        "nds", "dsi" -> probe.header(f, 0, 0x10)?.let { RomId(ascii(it, 0, 12), ascii(it, 0x0C, 4)) }
        "gba" -> probe.header(f, 0xA0, 0x10)?.let { RomId(ascii(it, 0, 12), ascii(it, 0x0C, 4)) }
        "gb", "gbc" -> probe.header(f, 0x134, 0x10)?.let { h ->
            // Colour-era carts end the title with a 4-letter code (e.g. "VPHE"); older ones use all 16 bytes for it.
            val code = ascii(h, 0x0B, 4).takeIf { c -> c.length == 4 && c.all { it.isUpperCase() || it.isDigit() } }.orEmpty()
            RomId(if (code.isNotEmpty()) ascii(h, 0, 11) else ascii(h, 0, 16), code)
        }
        "z64", "n64", "v64" -> probe.header(f, 0, 0x40)?.let { raw ->
            // Put the bytes in the native (big-endian .z64) order first: .v64 swaps each pair, .n64 each 4 bytes.
            val b = when {
                raw[0] == 0x37.toByte() && raw[1] == 0x80.toByte() -> ByteArray(raw.size) { i -> raw[i xor 1] }
                raw[0] == 0x40.toByte() && raw[1] == 0x12.toByte() -> ByteArray(raw.size) { i -> raw[(i and 3.inv()) + 3 - (i and 3)] }
                else -> raw
            }
            RomId(ascii(b, 0x20, 20), ascii(b, 0x3B, 4))
        }
        else -> null
    }
}

/** Letters and digits only, upper case, accents removed ("Pokémon White" -> "POKEMONWHITE"). */
private fun squash(s: String): String =
    java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

/**
 * Whether a ROM's internal title fits the game the recipe is for (its label, e.g. "Pokémon White Version Nintendo DS
 * ROM"). Internal titles are short and abbreviated ("POKEMON W"), so it's enough that the squashed title appears in
 * the squashed label, or that its first word (4+ letters) and the next word's first letter do. Null when the ROM has
 * no readable title.
 */
fun romTitleFits(title: String, label: String): Boolean? {
    val words = title.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }
    if (words.isEmpty() || squash(title).length < 3) return null
    val lab = squash(label)
    if (squash(title) in lab) return true
    val first = squash(words[0])
    if (first.length >= 4 && first in lab) {
        val next = words.getOrNull(1)?.let(::squash)?.firstOrNull() ?: return true
        val after = lab.substringAfter(first)
        return after.isEmpty() || after.first() == next || next.isDigit()
    }
    return false
}

private fun codeMatches(code: String, wanted: List<String>): Boolean {
    val c = code.uppercase()
    return wanted.any { w -> val u = w.uppercase(); if (u.length < 4) c.startsWith(u) else c == u }
}

/**
 * Checks one recipe against the folder. A file with fingerprints is matched strictly (see [checkOne]); a cue sheet
 * with none goes with the verified disc track beside it.
 */
fun checkRecipe(recipe: GameFilesRecipe, files: List<LocalFile>, probe: FileProbe, maxProbes: Int = 4, gameName: String = ""): List<FileCheck> {
    val checks = recipe.files.map { need -> checkOne(need, files, probe, maxProbes, gameName) }
    // A .cue is a few lines of text that every dumping tool writes a little differently, so it has no fingerprint to
    // check. When a disc track it belongs with was verified, the cue sheet to use is the one in that track's folder.
    val verifiedDirs = checks.filter { it.state == MatchState.Verified }.mapNotNull { it.file?.path?.substringBeforeLast('/', "") }.toSet()
    if (verifiedDirs.isEmpty()) return checks
    return checks.map { c ->
        val need = c.need
        val cueOnly = extsOf(need).let { it.isNotEmpty() && it.all { e -> e == "cue" } }
        if (!cueOnly || hasPrints(need) || c.state == MatchState.Verified) return@map c
        val beside = files.filter { !it.isDir && ext(it.name) == "cue" && it.path.substringBeforeLast('/', "") in verifiedDirs }
            .maxByOrNull { if (c.file?.path == it.path) 1 else 0 }
        if (beside != null) FileCheck(need, MatchState.Likely, beside, "In the same folder as the verified disc track.") else c
    }
}

private fun hasPrints(need: RequiredFile) =
    need.sha1.isNotEmpty() || need.sha256.isNotEmpty() || need.md5.isNotEmpty() || need.known.isNotEmpty()

/** The sizes the port's accepted dumps have, when every one of them says (a file of another size can't match). */
private fun okSizes(need: RequiredFile): Set<Long>? {
    if (need.sha1.isNotEmpty() || need.sha256.isNotEmpty() || need.md5.isNotEmpty()) return null
    val ok = need.known.filter { it.ok }
    if (ok.isEmpty() || ok.any { it.size == null }) return null
    return ok.mapNotNull { it.size }.toSet()
}

/**
 * [gameName]: the port's game, e.g. "The Legend of Zelda: Majora's Mask". Headers are compared against it as well as
 * the recipe's label, which often leaves words out ("Majora's Mask ROM named MM.z64" has no "Zelda" in it).
 *
 * - **Fingerprints known** (the port only takes certain dumps): strict. Only a matching fingerprint counts. Every
 *   candidate is checked (fingerprints are cached, and a file of a size no accepted dump has is skipped without
 *   reading it), and anything that doesn't match is "not a version this port takes", never the file to use. One that
 *   can't be checked yet (too big, or compressed) is [MatchState.Unconfirmed].
 * - **Nothing that identifies the file** (no fingerprints, exact names, disc IDs, game codes or title IDs): only a file
 *   named after the game, or one whose header says it's this game, counts. A random disc of the same kind doesn't.
 */
fun checkOne(need: RequiredFile, files: List<LocalFile>, probe: FileProbe, maxProbes: Int = 4, gameName: String = ""): FileCheck {
    val about = if (gameName.isBlank()) need.label else need.label + " " + gameName
    val ofKind = files.filter { looksRight(need, it) && (!need.nameMustFit || fitsGame(it, gameName)) }
        .sortedWith(compareByDescending<LocalFile> { hintScore(need, it, about) }.thenByDescending { it.size })
    if (ofKind.isEmpty()) return FileCheck(need, MatchState.Missing, null)
    // A game folder (PC and other computer games): the outermost one named after the game, not a folder inside it.
    if (need.kind == "any" && ofKind.first().isDir) {
        return FileCheck(need, MatchState.Found, ofKind.filter { it.isDir }.minBy { d -> d.path.count { it == '/' } })
    }
    if (need.kind != "file" && need.kind != "any") {
        // A folder recognised only by what's inside it (exefs + romfs): every extracted Switch game looks like that, so
        // its own title ID or its name has to say which game it is.
        if (need.children.isNotEmpty() && namesOf(need).isEmpty()) return checkLayoutFolder(need, ofKind, files, probe, gameName)
        val best = ofKind.first()
        return if (hintScore(need, best) >= 3 || need.children.isNotEmpty()) FileCheck(need, MatchState.Likely, best)
        else FileCheck(need, MatchState.Found, best)
    }
    if (hasPrints(need)) return strictCheck(need, ofKind, probe, about, gameName)

    // Nothing in the recipe tells one file of this kind from another: it has to be named after the game, or say so in
    // its header (a cartridge ROM's title, a GameCube disc's name).
    val identified = namesOf(need).isNotEmpty() || need.discIds.isNotEmpty() || need.gameCodes.isNotEmpty() || need.titleIds.isNotEmpty()
    var candidates = ofKind
    var looks: List<Pair<LocalFile, Quick>>? = null
    if (!identified && !need.nameMustFit && gameName.isNotBlank()) {
        val named = ofKind.filter { fitsGame(it, gameName) }.toSet()
        val l = ofKind.take(maxOf(maxProbes, 24)).map { it to quickLook(need, it, probe, about) }
        val byHeader = l.filter { it.second.verdict == Look.Right || it.second.verdict == Look.Fits }.map { it.first }.toSet()
        val keep = ofKind.filter { it in named || it in byHeader }
        if (keep.isEmpty()) {
            // Say so when a header names another game; otherwise it's simply not there.
            l.firstOrNull { it.second.verdict == Look.Other }?.let { (c, q) -> return FileCheck(need, MatchState.WrongGame, c, q.detail) }
            return FileCheck(need, MatchState.Missing, null, "No ${extsOf(need).firstOrNull()?.let { ".$it " } ?: ""}file named after the game.")
        }
        candidates = keep
        looks = l.filter { it.first in keep }
    }
    // 1. The quick look: what each candidate's header says (disc ID, or a ROM's title and game code).
    return headerVerdict(need, candidates, looks ?: candidates.take(maxOf(maxProbes, 12)).map { it to quickLook(need, it, probe, about) })
}

/**
 * A folder known only by its layout (e.g. exefs + romfs). In order: the title ID in its exefs/main.npdm is one the
 * recipe lists (Verified); the folder, or one above it, is named after the game (Likely); its title ID is another
 * game's (WrongGame); otherwise it could be any game, so it isn't counted (Unconfirmed, asking for a better name).
 */
private fun checkLayoutFolder(need: RequiredFile, ofKind: List<LocalFile>, files: List<LocalFile>, probe: FileProbe, gameName: String): FileCheck {
    val want = need.titleIds.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
    val byPath = files.associateBy { it.path.lowercase() }
    val ids = HashMap<LocalFile, String>()
    for (c in ofKind.take(16)) {
        // The game folder (exefs/main.npdm), or the exefs folder itself (main.npdm).
        val npdm = byPath["${c.path.lowercase()}/exefs/main.npdm"] ?: byPath["${c.path.lowercase()}/main.npdm"] ?: continue
        switchTitleId(probe, npdm)?.let { ids[c] = it }
    }
    ids.entries.firstOrNull { it.value in want }?.let { (c, id) -> return FileCheck(need, MatchState.Verified, c, "Title ID $id") }
    // A folder whose title ID says it's another game doesn't count, whatever it's called.
    val notOther = ofKind.filter { c -> want.isEmpty() || ids[c] == null }
    val named = if (gameName.isBlank()) notOther else notOther.filter { fitsGame(it, gameName) }
    named.minByOrNull { c -> c.path.count { it == '/' } }?.let { return FileCheck(need, MatchState.Likely, it) }
    if (want.isNotEmpty()) ids.entries.firstOrNull()?.let { (c, id) ->
        return FileCheck(need, MatchState.WrongGame, c, "This is another game (title ID $id).")
    }
    val c = ofKind.first()
    return FileCheck(need, MatchState.Unconfirmed, c,
        "It has ${need.children.joinToString(" and ")}, but nothing says it's this game. Rename the folder after the game and check again.")
}

/** The program (title) ID in a Switch exefs/main.npdm: META header, then the ACI0 block it points to. Null if unreadable. */
private fun switchTitleId(probe: FileProbe, npdm: LocalFile): String? {
    val meta = probe.header(npdm, 0, 0x80) ?: return null
    if (String(meta, 0, 4, Charsets.US_ASCII) != "META") return null
    fun u32(b: ByteArray, at: Int) = (b[at].toLong() and 0xFF) or ((b[at + 1].toLong() and 0xFF) shl 8) or
        ((b[at + 2].toLong() and 0xFF) shl 16) or ((b[at + 3].toLong() and 0xFF) shl 24)
    val aci0 = u32(meta, 0x70)
    if (aci0 <= 0 || aci0 > 1_000_000) return null
    val block = probe.header(npdm, aci0, 0x18) ?: return null
    if (String(block, 0, 4, Charsets.US_ASCII) != "ACI0") return null
    val id = (u32(block, 0x14) shl 32) or u32(block, 0x10)
    return "%016X".format(id)
}

/** A file whose fingerprints are known: only a match counts (see [checkOne]). */
private fun strictCheck(need: RequiredFile, candidates: List<LocalFile>, probe: FileProbe, about: String, gameName: String): FileCheck {
    val sizes = okSizes(need)
    // Files named after the game go first; after those, the biggest (a disc image beats a stray small file).
    val byName = if (gameName.isBlank()) candidates else candidates.sortedByDescending { fitsGame(it, gameName) }
    val looks = byName.take(80).map { it to quickLook(need, it, probe, about) }
    // The right game first (by header), then the rest; a header naming another game last.
    val order = looks.sortedBy { (_, l) -> when (l.verdict) { Look.Right -> 0; Look.Fits -> 1; Look.Unknown -> 2; Look.WrongRelease -> 3; Look.Other -> 4 } }
    var pending: Pair<LocalFile, Quick>? = null
    var packed: Pair<LocalFile, Quick>? = null
    var refused: FileCheck? = null
    var nearest: Pair<LocalFile, Quick>? = null
    var checked = 0
    for ((c, l) in order) {
        if (ext(c.name) in PACKED_EXT) { if (l.verdict != Look.Other) packed = packed ?: (c to l); continue }
        // No accepted dump is this size: it can't be one (checked without reading the file).
        if (sizes != null && c.size !in sizes) { if (l.verdict == Look.Right || l.verdict == Look.Fits) nearest = nearest ?: (c to l); continue }
        if (!probe.canHash(c)) { pending = pending ?: (c to l); continue }
        // Without sizes to go by, read at most 60 (each can take seconds on a phone the first time; then it's cached).
        if (sizes == null && checked >= 60) break
        checked++
        val h = probe.hashes(c) ?: continue
        val m = matchPrints(need, h)
        if (m != null) {
            val dump = m.dump
            if (dump == null || dump.ok) return FileCheck(need, MatchState.Verified, c, dump?.label ?: l.detail)
            refused = refused ?: FileCheck(need, MatchState.WrongVersion, c, "${dump.label}: this release isn't supported by this port.")
        } else if (l.verdict == Look.Right || l.verdict == Look.Fits || (gameName.isNotBlank() && fitsGame(c, gameName))) {
            nearest = nearest ?: (c to l)
        }
    }
    pending?.let { (c, l) ->
        return FileCheck(need, MatchState.Unconfirmed, c, listOfNotNull(l.detail, "Its fingerprint isn't checked yet.").joinToString(" · "), canFingerprint = true)
    }
    refused?.let { return it }
    nearest?.let { (c, l) ->
        return FileCheck(need, MatchState.WrongVersion, c,
            listOfNotNull(l.detail, "It's this game, but not a version this port takes (another release, or trimmed or patched).").joinToString(" · "))
    }
    packed?.let { (c, l) ->
        return FileCheck(need, MatchState.Unconfirmed, c,
            listOfNotNull(l.detail, "Compressed (.${ext(c.name)}), so it can't be checked: this port needs the exact dump.").joinToString(" · "))
    }
    val kind = extsOf(need).firstOrNull()?.let { ".$it" } ?: "matching"
    return FileCheck(need, MatchState.Missing, null, "None of your $kind files is a version this port takes.")
}

private enum class Look { Right, Fits, Unknown, WrongRelease, Other }
private class Quick(val verdict: Look, val detail: String?)

/** What a file's header says, without reading the whole file. */
private fun quickLook(need: RequiredFile, c: LocalFile, probe: FileProbe, about: String = need.label): Quick {
    val e = ext(c.name)
    // Disc images of other consoles (an Xbox .iso for a PlayStation 2 port, and the other way round).
    if (need.discIds.isEmpty() && e in CONSOLE_DISC_EXT) consoleLook(need, c, probe)?.let { return it }
    DISC_HEADER_AT[e]?.let { at ->
        // No disc IDs in the recipe: the disc's own title (in its header, after the ID) says which game it is.
        if (need.discIds.isEmpty()) {
            val h = probe.header(c, at, 0x60) ?: return Quick(Look.Unknown, null)
            if (!nintendoDisc(h)) return Quick(Look.Unknown, null)
            val id = String(h, 0, 6, Charsets.US_ASCII)
            val title = String(h, 0x20, 0x40, Charsets.ISO_8859_1).substringBefore('\u0000').trim()
            return when (romTitleFits(title, about)) {
                true -> Quick(Look.Fits, "Disc $id · $title")
                false -> Quick(Look.Other, "This is a different disc: ${title.ifBlank { id }}.")
                null -> Quick(Look.Unknown, null)
            }
        }
        val h = probe.header(c, at, 0x20) ?: return Quick(Look.Unknown, null)
        // A recipe with disc IDs wants a GameCube / Wii disc: an image without their magic word is some other console's
        // disc (an Xbox or PlayStation .iso), not this game.
        if (!nintendoDisc(h)) return Quick(Look.Other, "This isn't a GameCube or Wii disc (${c.name}).")
        val id = String(h, 0, 6, Charsets.US_ASCII).uppercase()
        return if (id in need.discIds.map { it.uppercase() }) Quick(Look.Right, "Disc $id")
        // Same game, other region: GameCube/Wii IDs share the first 3 letters (e.g. R8AE01 / R8AP01).
        else if (need.discIds.any { it.length >= 3 && id.startsWith(it.take(3).uppercase()) }) Quick(Look.WrongRelease, "Disc $id isn't one of the supported releases.")
        else if (id.all { it.isLetterOrDigit() }) Quick(Look.Other, "This is a different disc ($id).")
        else Quick(Look.Unknown, null)
    }
    if (e !in CART_EXT) return Quick(Look.Unknown, null)
    val id = readRomId(c, probe) ?: return Quick(Look.Unknown, null)
    val shown = listOf(id.title, id.code).filter { it.isNotBlank() }.joinToString(" · ")
    val fits = romTitleFits(id.title, about)
    if (need.gameCodes.isNotEmpty() && id.code.isNotBlank()) {
        if (codeMatches(id.code, need.gameCodes)) return Quick(Look.Right, shown)
        if (fits == true || need.gameCodes.any { it.length >= 3 && id.code.uppercase().startsWith(it.take(3).uppercase()) }) {
            return Quick(Look.WrongRelease, "${id.title.ifBlank { id.code }} (${id.code}) isn't one of the supported releases.")
        }
        return otherOrMaybe(need, c, id, about)
    }
    return when (fits) {
        true -> Quick(Look.Fits, shown)
        null -> Quick(Look.Unknown, null)
        false -> otherOrMaybe(need, c, id, about)
    }
}

/**
 * Header names another game. Some internal titles are abbreviated past recognition: if the file's name fits (or is
 * exactly the name the recipe asks for, like MM.z64), don't rule it out.
 */
private fun otherOrMaybe(need: RequiredFile, c: LocalFile, id: RomId, about: String = need.label): Quick {
    val shown = id.title.ifBlank { id.code }
    val namedRight = namesOf(need).any { it.equals(c.name, ignoreCase = true) }
    return if (namedRight || romTitleFits(c.name.substringBeforeLast('.'), about) == true) Quick(Look.Unknown, "Its header reads \"$shown\". Check it's the right game.")
    else Quick(Look.Other, "This is a different game: ${shown.ifBlank { c.name }}.")
}

/** A fingerprint match: the known dump it is, or null when it matched a plain (unlabelled) fingerprint. */
private class PrintMatch(val dump: KnownDump?)

/** The known dump (or plain-list fingerprint) this file matches, if any. */
private fun matchPrints(need: RequiredFile, h: FileHashes): PrintMatch? {
    for (v in listOfNotNull(h, h.noHeader)) {
        need.known.firstOrNull { k ->
            (k.sha1 != null && k.sha1.equals(v.sha1, true)) || (k.md5 != null && k.md5.equals(v.md5, true)) ||
                (k.sha256 != null && k.sha256.equals(v.sha256, true))
        }?.let { return PrintMatch(it) }
        val plain = (v.sha1 != null && need.sha1.any { it.equals(v.sha1, true) }) ||
            (v.sha256 != null && need.sha256.any { it.equals(v.sha256, true) }) ||
            (v.md5 != null && need.md5.any { it.equals(v.md5, true) })
        if (plain) return PrintMatch(null)
    }
    return null
}

/** No fingerprints in the recipe: decide from headers and names alone. */
private fun headerVerdict(need: RequiredFile, candidates: List<LocalFile>, looks: List<Pair<LocalFile, Quick>>): FileCheck {
    val best = candidates.first()
    looks.firstOrNull { it.second.verdict == Look.Right }?.let { (c, l) -> return FileCheck(need, MatchState.Verified, c, l.detail) }
    looks.firstOrNull { it.second.verdict == Look.Fits }?.let { (c, l) -> return FileCheck(need, MatchState.Likely, c, l.detail) }
    looks.firstOrNull { it.second.verdict == Look.Unknown }?.let { (c, l) ->
        return FileCheck(need, if (hintScore(need, c) >= 3) MatchState.Likely else MatchState.Found, c, l.detail)
    }
    looks.firstOrNull { it.second.verdict == Look.WrongRelease }?.let { (c, l) -> return FileCheck(need, MatchState.WrongVersion, c, l.detail) }
    looks.firstOrNull { it.second.verdict == Look.Other }?.let { (c, l) -> return FileCheck(need, MatchState.WrongGame, c, l.detail) }
    return FileCheck(need, if (hintScore(need, best) >= 3) MatchState.Likely else MatchState.Found, best)
}

/** Overall: ready when every required file is at least Found and nothing required is missing or the wrong version. */
fun List<FileCheck>.readyToPlay(): Boolean =
    filter { !it.need.optional }.all { it.state == MatchState.Verified || it.state == MatchState.Likely || it.state == MatchState.Found }

// ------------------------------------------------------------------ Which console a disc image is for

/** Console families for disc images. PS1 and PS2 discs share one marker, so they're one family here. */
enum class DiscConsole(val label: String) {
    Xbox("original Xbox"), Xbox360("Xbox 360"), XboxAny("Xbox"),
    PlayStation("PlayStation 1/2"), PSP("PSP"), PS3("PS3"), GameCube("GameCube / Wii");

    /** Whether a disc found to be [found] can be what this (wanted) console needs. */
    fun accepts(found: DiscConsole): Boolean = when {
        this == found -> true
        found == XboxAny -> this == Xbox || this == Xbox360
        this == XboxAny -> found == Xbox || found == Xbox360
        else -> false
    }
}

/** What a disc image's own headers say: its console, and its serial (e.g. SLUS-21503) when it can be read. */
data class DiscInfo(val console: DiscConsole, val serial: String? = null)

private val CONSOLE_DISC_EXT = setOf("iso", "xiso", "gcm", "bin", "img")

/** The console a recipe's file is for, from its label and title IDs; null when it doesn't say. */
fun wantedConsole(need: RequiredFile): DiscConsole? {
    val l = need.label.lowercase()
    val ids = need.titleIds.joinToString(" ").uppercase()
    return when {
        "xbox 360" in l || "xbox360" in l || "x360" in l -> DiscConsole.Xbox360
        "original xbox" in l || Regex("""\bxbox\b(?! ?360| one| series)""").containsMatchIn(l) -> DiscConsole.Xbox
        "gamecube" in l || Regex("""\bwii\b(?! ?u)""").containsMatchIn(l) -> DiscConsole.GameCube
        "ps3" in l || "playstation 3" in l || Regex("""\b(BL|BC|NP)[A-Z]{2}[-_ ]?\d{5}""").containsMatchIn(ids) -> DiscConsole.PS3
        "psp" in l || Regex("""\bU[CL][A-Z]{2}[-_ ]?\d{5}""").containsMatchIn(ids) -> DiscConsole.PSP
        "ps2" in l || "playstation 2" in l || "ps1" in l || "psx" in l || Regex("""\bplaystation\b""").containsMatchIn(l) ||
            Regex("""\bS[CL][A-Z]{2}[-_ ]?\d{5}""").containsMatchIn(ids) -> DiscConsole.PlayStation
        else -> null
    }
}

/**
 * Reads a disc image's headers (a few small reads, never the whole file):
 * - GameCube / Wii: the magic word in the disc header.
 * - PlayStation family: an ISO 9660 volume whose system name is PLAYSTATION (PS1/PS2, serial from SYSTEM.CNF) or
 *   PSP GAME (serial from UMD_DATA.BIN); PS3 discs say "PlayStation3" (with the serial) in their second sector.
 *   Raw .bin images (2352-byte sectors) are read too.
 * - Xbox: the XDVDFS marker, in a plain "xiso" or where full original-Xbox / Xbox 360 dumps keep their game
 *   partition; then default.xbe (original Xbox) or default.xex (Xbox 360) in the root folder tells them apart.
 */
fun readDiscInfo(f: LocalFile, probe: FileProbe): DiscInfo? {
    fun ascii(b: ByteArray, from: Int, len: Int) = String(b, from, minOf(len, b.size - from), Charsets.ISO_8859_1)
    fun u32(b: ByteArray, at: Int) = (b[at].toLong() and 0xFF) or ((b[at + 1].toLong() and 0xFF) shl 8) or
        ((b[at + 2].toLong() and 0xFF) shl 16) or ((b[at + 3].toLong() and 0xFF) shl 24)

    // GameCube / Wii (plain image).
    probe.header(f, 0, 0x20)?.let { if (nintendoDisc(it)) return DiscInfo(DiscConsole.GameCube, ascii(it, 0, 6)) }

    // ISO 9660 (PlayStation family). Raw images keep 2048 bytes of data 24 bytes into each 2352-byte sector.
    val raw = ext(f.name) in setOf("bin", "img") && f.size % 2352L == 0L
    fun sectorAt(lba: Long): Long = if (raw) lba * 2352L + 24L else lba * 2048L
    probe.header(f, sectorAt(16), 0xBE)?.let { pvd ->
        if (pvd[0] == 1.toByte() && ascii(pvd, 1, 5) == "CD001") {
            val system = ascii(pvd, 8, 32).trim().uppercase()
            // The root folder (its record sits at byte 156 of the volume descriptor).
            val rootLba = u32(pvd, 156 + 2)
            val rootLen = u32(pvd, 156 + 10).coerceAtMost(8192L).toInt()
            fun rootFile(name: String): Pair<Long, Int>? {
                val dir = probe.header(f, sectorAt(rootLba), rootLen) ?: return null
                var i = 0
                while (i < dir.size) {
                    val len = dir[i].toInt() and 0xFF
                    if (len == 0) { i = (i / 2048 + 1) * 2048; continue }
                    if (i + 33 > dir.size) break
                    val nameLen = dir[i + 32].toInt() and 0xFF
                    val n = ascii(dir, i + 33, nameLen).substringBefore(';').uppercase()
                    if (n == name) return u32(dir, i + 2) to u32(dir, i + 10).coerceAtMost(4096L).toInt()
                    i += len
                }
                return null
            }
            when {
                system.startsWith("PSP") -> return DiscInfo(DiscConsole.PSP, rootFile("UMD_DATA.BIN")?.let { (lba, n) -> probe.header(f, sectorAt(lba), minOf(n, 64)) }?.let { serialIn(ascii(it, 0, it.size)) })
                system.startsWith("PLAYSTATION") -> return DiscInfo(DiscConsole.PlayStation, rootFile("SYSTEM.CNF")?.let { (lba, n) -> probe.header(f, sectorAt(lba), minOf(n, 256)) }?.let { serialIn(ascii(it, 0, it.size)) })
                // Any other ISO 9660 disc (a PS3 disc, a PC disc...): the checks below decide.
                else -> Unit
            }
        }
    }
    probe.header(f, 0x800, 0x20)?.takeIf { ascii(it, 0, 12) == "PlayStation3" }?.let { return DiscInfo(DiscConsole.PS3, serialIn(ascii(it, 16, 16))) }

    // Xbox / Xbox 360: XDVDFS at 0x10000 into the game partition (plain xiso, XGD1, XGD2, XGD3 layouts).
    for (base in listOf(0L, 0x18300000L, 0xFD90000L, 0x2080000L)) {
        if (base + 0x10000L + 0x20 > f.size && f.size > 0) continue
        val vd = probe.header(f, base + 0x10000L, 0x20) ?: continue
        if (ascii(vd, 0, 20) != "MICROSOFT*XBOX*MEDIA") continue
        val rootSector = u32(vd, 20)
        val rootSize = u32(vd, 24).coerceAtMost(16384L).toInt()
        val dir = probe.header(f, base + rootSector * 2048L, rootSize)?.let { ascii(it, 0, it.size).lowercase() }.orEmpty()
        return DiscInfo(
            when {
                "default.xex" in dir -> DiscConsole.Xbox360
                "default.xbe" in dir -> DiscConsole.Xbox
                else -> DiscConsole.XboxAny
            },
        )
    }
    return null
}

private fun serialIn(text: String) = Regex("""([A-Z]{4})[_-]?(\d{3})\.?(\d{2})""").find(text.uppercase())?.let { "${it.groupValues[1]}-${it.groupValues[2]}${it.groupValues[3]}" }

private fun normSerial(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

/**
 * For a recipe that wants a disc of a known console: a disc of another console is a different game ("This is an
 * Xbox 360 disc, not a PlayStation 2 one"); with title IDs in the recipe, the disc's own serial decides the release.
 * Null when there's nothing to say (no console in the recipe, or the image can't be read).
 */
private fun consoleLook(need: RequiredFile, c: LocalFile, probe: FileProbe): Quick? {
    val wanted = wantedConsole(need) ?: return null
    val info = readDiscInfo(c, probe) ?: return null
    if (!wanted.accepts(info.console)) {
        return Quick(Look.Other, "This is a ${info.console.label} disc, not a ${wanted.label} one (${c.name}).")
    }
    val nameFits = romTitleFits(c.name.substringBeforeLast('.').substringBeforeLast(".xiso"), need.label) == true
    val serial = info.serial
    if (serial != null && need.titleIds.isNotEmpty()) {
        return if (need.titleIds.any { normSerial(it) == normSerial(serial) }) Quick(Look.Right, "${info.console.label} disc $serial")
        else if (nameFits) Quick(Look.WrongRelease, "Disc $serial isn't one of the supported releases.")
        else Quick(Look.Other, "This is a different disc ($serial).")
    }
    // The right console. A file name that fits the game makes it the likely one.
    return Quick(if (nameFits) Look.Fits else Look.Unknown, listOfNotNull("${info.console.label} disc", serial).joinToString(" "))
}
