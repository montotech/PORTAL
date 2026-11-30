package games.androidports.core

import kotlinx.serialization.Serializable

// Mirrors catalog schema v1 (see androidports-catalog/schema/catalog.schema.json).
// Every optional field has a default so older/newer catalogs still parse; unknown keys are ignored.

@Serializable
data class Manifest(
    val schemaVersion: Int,
    val version: String,
    val updatedAt: String = "",
    val imageBase: String,
    val files: Map<String, FileEntry>,
)

@Serializable
data class FileEntry(val path: String, val sha256: String, val bytes: Long = 0, val count: Int = 0)

@Serializable
data class FileOf<T>(val schemaVersion: Int, val count: Int = 0, val items: List<T> = emptyList())

@Serializable
data class IdName(val id: String, val name: String = "")

@Serializable
data class GithubRef(val owner: String, val repo: String, val url: String)

@Serializable
data class PortInfo(
    val type: String? = null,
    val methods: List<String> = emptyList(),
    val source: String? = null,
    val openSource: Boolean? = null,
    val controllerSupport: List<String> = emptyList(),
    val requiresGameFiles: List<String> = emptyList(),
    /** Softr "Game Files System": which system the user's own game files come from (e.g. Xbox 360). */
    val gameFilesSystem: List<String> = emptyList(),
    /** true = Ready To Run, false = Requires Game Files, null = unknown. */
    val readyToRun: Boolean? = null,
    val minAndroid: String? = null,
    val dualScreen: String? = null,
    val requirements: PortRequirements = PortRequirements(),
)

/** What a port needs from the device (Softr requirement fields). RAM as labels like "6GB"; storage in GB. */
@Serializable
data class PortRequirements(
    val minRam: String? = null,
    val recommendedRam: String? = null,
    val storageGb: Double? = null,
    val gpuArchitectures: List<String> = emptyList(),
    val gpuKnownIssues: List<String> = emptyList(),
    val cpuArchitectures: List<String> = emptyList(),
)

@Serializable
data class Pricing(val price: Double = 0.0, val isFree: Boolean = true, val freeDemo: Boolean? = null)

/** A Premium port: one marked as an Official port (Port Type in the Games table), whatever its price. */
val Game.isPremium: Boolean get() = port.type?.contains("official", ignoreCase = true) == true

@Serializable
data class GameDates(
    val originalRelease: String? = null,
    val lastRelease: String? = null,
    val lastChecked: String? = null,
    val added: String? = null,
)

@Serializable
data class GameLinks(
    val source: String? = null,
    val github: GithubRef? = null,
    /** Tracked download redirect; null when delisted. */
    val download: String? = null,
    /** obtainium://app/... deep link; null when delisted or pre-release. */
    val obtainium: String? = null,
)

@Serializable
data class GameStats(
    val githubStars: Double? = null,
    val officialRating: Double? = null,
    val communityScore: Double? = null,
    /** Visitors' star rating (0.5–5), the recency-weighted average the website shows; null until someone rates it. */
    val communityRating: Double? = null,
    val reviewCount: Double = 0.0,
    val downloads: Double = 0.0,
    val popularity: Double = 0.0,
    /** Downloads in about the last 7 days (the catalog Worker keeps daily snapshots). */
    val downloadsWeek: Double = 0.0,
)

@Serializable
data class GameFlags(val delisted: Boolean = false, val preRelease: Boolean = false, val featured: Boolean = false)

@Serializable
data class CompatSummary(
    val reports: Int,
    val average: Double,
    val rating: String,
    val counts: Map<String, Int> = emptyMap(),
)

@Serializable
data class Game(
    val id: String,
    val name: String,
    val developer: String? = null,
    val cover: String? = null,
    val screenshots: List<String> = emptyList(),
    /** Softr "Fan Art": the game page's banner art. */
    val fanArt: String? = null,
    /** Softr "Screenshot": the banner when there's no fan art. */
    val screenshot: String? = null,
    /** Softr "Logo" (not shown yet). */
    val logo: String? = null,
    val video: String? = null,
    val summary: String? = null,
    val storyline: String? = null,
    val installSummary: String? = null,
    val notes: String? = null,
    val genres: List<String> = emptyList(),
    val themes: List<String> = emptyList(),
    val perspectives: List<String> = emptyList(),
    val modes: List<String> = emptyList(),
    /** The site's own Game Mode column (Single Player, Online Multiplayer, Local Wireless, Co-Op...). */
    val playModes: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
    val collections: List<String> = emptyList(),
    val badges: List<String> = emptyList(),
    val port: PortInfo = PortInfo(),
    val pricing: Pricing = Pricing(),
    val dates: GameDates = GameDates(),
    val originalDevelopers: List<IdName> = emptyList(),
    val originalPublishers: List<IdName> = emptyList(),
    val links: GameLinks = GameLinks(),
    val igdbId: String? = null,
    /** The port's exact Android app id, when known (from installs through PORTAL, or set by hand). */
    val packageName: String? = null,
    val stats: GameStats = GameStats(),
    val flags: GameFlags = GameFlags(),
    val recommendedHandheldIds: List<String> = emptyList(),
    val searchText: String = "",
    val compat: CompatSummary? = null,
    /** Game files wizard recipe (approved in Softr), or null. */
    val gameFiles: GameFilesRecipe? = null,
)

/** What a port needs from the player's own copy of the game, and how it gets there. */
@Serializable
data class GameFilesRecipe(
    val files: List<RequiredFile> = emptyList(),
    val delivery: FileDelivery = FileDelivery(),
    val steps: List<String> = emptyList(),
    val requirements: List<String> = emptyList(),
    val notes: String? = null,
    val source: String? = null,
)

@Serializable
data class RequiredFile(
    val id: String,
    val label: String,
    /** "file" or "folder". */
    val kind: String = "file",
    val optional: Boolean = false,
    val extensions: List<String> = emptyList(),
    val names: List<String> = emptyList(),
    /** One exact file name the port expects (some recipes give it this way instead of in [names]). */
    val fileName: String? = null,
    /** For folders: names that must be inside. */
    val children: List<String> = emptyList(),
    val sha1: List<String> = emptyList(),
    val sha256: List<String> = emptyList(),
    val md5: List<String> = emptyList(),
    /** Known dumps with the release each one is (from No-Intro / Redump), so the wizard can say which one you have. */
    val known: List<KnownDump> = emptyList(),
    /** GameCube/Wii disc IDs (first 6 bytes of the disc header). */
    val discIds: List<String> = emptyList(),
    /**
     * Cartridge game codes read from a ROM's header (DS, GBA, N64, Game Boy Color), e.g. "IRAO" for Pokémon White
     * (USA/Europe). A 3-letter code matches every region of that game.
     */
    val gameCodes: List<String> = emptyList(),
    val titleIds: List<String> = emptyList(),
    val minBytes: Long? = null,
    val maxBytes: Long? = null,
    /**
     * Only files (or folders) named after the game count. Set on the wizard PORTAL makes for a port that has no
     * approved recipe yet ([genericRecipe]), where nothing else tells one disc image from another. Kind "any" there
     * means a file or a folder.
     */
    val nameMustFit: Boolean = false,
)

/** One known dump of a file: its fingerprint(s) and the release it is. [ok] false = a real release the port doesn't take. */
@Serializable
data class KnownDump(
    val label: String,
    val ok: Boolean = true,
    val sha1: String? = null,
    val md5: String? = null,
    val sha256: String? = null,
    val crc32: String? = null,
    val size: Long? = null,
)

@Serializable
data class FileDelivery(
    /** picker | folder | open_with | app_data | computer */
    val mode: String = "picker",
    val button: String? = null,
    val path: String? = null,
    val `package`: String? = null,
    val fileName: String? = null,
    val guide: String? = null,
    val needsHostApp: String? = null,
    val keepInPlace: Boolean = false,
    val openAppFirst: Boolean = false,
    val sameFolder: Boolean = false,
    val notInAndroidData: Boolean = false,
    val manual: Boolean = false,
)

@Serializable
data class Chipset(
    val id: String,
    val name: String? = null,
    val manufacturer: String? = null,
    val performance: String? = null,
    val score: Double? = null,
)

@Serializable
data class Coupon(
    val id: String,
    val name: String? = null,
    val code: String? = null,
    val amount: String? = null,
    val store: String? = null,
    val expires: String? = null,
)

@Serializable
data class HandheldLinks(val affiliate: String? = null, val store: String? = null)

@Serializable
data class Handheld(
    val id: String,
    val apId: Int? = null,
    val name: String,
    val model: String? = null,
    val company: String? = null,
    val hero: String? = null,
    val images: List<String> = emptyList(),
    val status: String? = null,
    val flares: List<String> = emptyList(),
    val type: String? = null,
    val formFactor: String? = null,
    val size: String? = null,
    val aspectRatio: String? = null,
    val chipsets: List<Chipset> = emptyList(),
    val performance: String? = null,
    val performanceScore: Double? = null,
    val priceTier: String? = null,
    val price: Double? = null,
    val ram: List<String> = emptyList(),
    val gpu: String? = null,
    val gpuArch: String? = null,
    val androidVersions: List<String> = emptyList(),
    val controls: List<String> = emptyList(),
    val features: List<String> = emptyList(),
    val activeCooling: Boolean? = null,
    val videoOut: Boolean? = null,
    val released: String? = null,
    val notes: String? = null,
    val reviewVideo: String? = null,
    val links: HandheldLinks = HandheldLinks(),
    val recommendedPortIds: List<String> = emptyList(),
    val coupons: List<Coupon> = emptyList(),
    /** Softr "Featured" checkbox: shown in the Devices page's Featured block. */
    val featured: Boolean = false,
)

@Serializable
data class GameCollection(
    val id: String,
    val name: String,
    val slug: String? = null,
    val description: String? = null,
    val hero: String? = null,
    val accentColor: String? = null,
    val sortOrder: Double? = null,
)

@Serializable
data class Platform(
    val id: String,
    val name: String,
    val gamesPlatformLabel: String,
    val slug: String? = null,
    val description: String? = null,
    val hero: String? = null,
    val accentColor: String? = null,
    val sortOrder: Double? = null,
)

@Serializable
data class Report(
    val id: String,
    val gameId: String,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val processor: String? = null,
    val ram: String? = null,
    val otherSpecs: String? = null,
    /** The port version it was tested on, when the reporter gave one. */
    val portVersion: String? = null,
    val rating: String,
    val notes: String? = null,
    val submitted: String? = null,
)

/** Fully loaded, in-memory catalog. Small (hundreds of rows), so no database is needed. */
data class Catalog(
    val version: String,
    val imageBase: String,
    val games: List<Game>,
    val handhelds: List<Handheld>,
    val collections: List<GameCollection>,
    val platforms: List<Platform>,
    val reports: List<Report>,
) {
    private val gamesById = games.associateBy { it.id }
    private val handheldsById = handhelds.associateBy { it.id }

    fun game(id: String): Game? = gamesById[id]
    fun handheld(id: String): Handheld? = handheldsById[id]
    private val reportsByGame by lazy { reports.groupBy { it.gameId } }
    private val handheldsByName by lazy { handhelds.associateBy { it.name.lowercase() } }

    /** A game's reports, from an index built once per catalog. */
    fun reportsFor(gameId: String): List<Report> = reportsByGame[gameId].orEmpty()
    /** A device by its exact name (any letter case), for reports that name a device without linking it. */
    fun handheldNamed(name: String?): Handheld? = name?.let { handheldsByName[it.trim().lowercase()] }
    fun imageUrl(path: String?): String? = path?.let {
        // A game the user added from their own apps: its app icon (the app loads these itself).
        if (it.startsWith("appicon:")) it else imageBase.trimEnd('/') + "/" + it.trimStart('/')
    }

    /** Reports per handheld id, worked out once per catalog (several screens need it). */
    val deviceReportCounts: Map<String, Int> by lazy { handhelds.associate { it.id to reportsForDevice(it).size } }
}
