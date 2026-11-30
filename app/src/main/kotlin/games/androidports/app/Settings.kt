package games.androidports.app

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Dark, Light }
enum class ViewMode { Grid, List }
enum class DockPosition { Top, Bottom }
enum class LibraryView(val label: String) {
    CoverFlow("Cover Flow"), DepthStream("Depth Stream"), Blades("Blades"), ChannelRow("Channel Row"), List("List"), Grid("Grid"),
}
enum class VibrationTarget(val label: String) { Device("Device Only"), Controller("Controller Only"), Both("Both") }
enum class ControllerStyle(val label: String) { Xbox("Xbox"), Nintendo("Nintendo"), PlayStation("PlayStation") }

/** How the on-screen controller buttons are coloured: their real colours, grey, or light grey (an inverted grey). */
enum class ButtonTone(val label: String) { Color("Color"), Mono("Mono"), Light("Light") }

/** What the second screen shows after a minute without input (dual-screen handhelds). */
enum class ScreensaverStyle(val label: String) { Disabled("Disabled"), GameArt("Game Art"), CoverWall("Cover Wall"), FallingCovers("Falling Covers"), Pipes("Pipes"), Starfield("Starfield") }

/** Potato Mode: Auto turns it on for low-powered devices (see Potato.lowPowered). */
enum class PotatoMode(val label: String) { Auto("Auto"), On("On"), Off("Off") }
enum class GridSize(val label: String, val minCellDp: Int) { Compact("Compact", 100), Comfortable("Comfortable", 120), Large("Large", 160) }

data class Settings(
    val theme: ThemeMode = ThemeMode.Dark,
    val animatedBackground: Boolean = true,
    val backgroundArt: Boolean = true,
    val gridSize: GridSize = GridSize.Comfortable,
    val gamesView: ViewMode = ViewMode.Grid,
    val handheldsView: ViewMode = ViewMode.Grid,
    val compatView: ViewMode = ViewMode.Grid,
    /** gameId -> package name of the app the user told us is the installed port. */
    val installed: Map<String, String> = emptyMap(),
    /** PadAction name -> PadButton name; empty means all defaults. */
    val controls: Map<String, String> = emptyMap(),
    /** False until the first-run setup has been finished or skipped. */
    val setupDone: Boolean = false,
    val vibration: Boolean = false,
    val vibrationTarget: VibrationTarget = VibrationTarget.Device,
    /** 0.1 (gentle) .. 1.0 (strong). */
    val vibrationStrength: Float = 0.5f,
    val controllerStyle: ControllerStyle = ControllerStyle.Xbox,
    /** Button colouring chosen for each controller style (Color when not set). */
    val buttonTones: Map<ControllerStyle, ButtonTone> = emptyMap(),
    /** Off hides paid ports everywhere in the app. */
    val showPremium: Boolean = true,
    /** The Suggested Ports section on the User tab (its X turns this off). */
    val showSuggested: Boolean = true,
    /** "gameId|package" pairs the user said aren't the installed port (auto-detection skips them). */
    val rejectedMatches: Set<String> = emptySet(),
    /** User page → Your Interests: systems and genres that drive the For You rail. */
    val favoriteSystems: Set<String> = emptySet(),
    val favoriteGenres: Set<String> = emptySet(),
    val favoritePerspectives: Set<String> = emptySet(),
    /** Where the page dock sits with the screen upright (portrait) and sideways (landscape). */
    val dockPortrait: DockPosition = DockPosition.Bottom,
    val dockLandscape: DockPosition = DockPosition.Top,
    val libraryView: LibraryView = LibraryView.CoverFlow,
    /** The page the app opens on (a MainTab name): Home unless changed in Settings › Navigate. */
    val launchPage: String = "Home",
    /** The dock's pages in the user's order (page names); empty = the default order. */
    val dockOrder: List<String> = emptyList(),
    val potatoMode: PotatoMode = PotatoMode.Auto,
    /** Dual-screen handhelds: the game panel and screensaver on the other screen. */
    /** Second screen panel: null until the user sets it (then on only for devices with a second screen). */
    val companionScreen: Boolean? = null,
    /** The style picked in Settings, or null for the default ([saverStyle]: Game Art in Potato Mode, else Cover Wall). */
    val screensaver: ScreensaverStyle? = null,
    /** Seconds without input before the screensaver starts; 0 = never. */
    /** Seconds without input before the screensaver; 0 = never; null = not set (see [saverTimeout]). */
    val screensaverTimeout: Int? = null,
    /** Keeps pages clear of a notch or camera hole (whatever the screen reports, in every orientation). */
    val notchCorrection: Boolean = false,
    /** Ultrawide View: slimmer dock, search row and tabs at the top, leaving more height for the page. */
    val ultrawide: Boolean = false,
    /** Apps the user added to their Play tab themselves (package names), beside the ports PORTAL recognises. */
    val customGames: List<String> = emptyList(),
    /** The catalog handheld the user confirmed this phone is (when it couldn't be recognised automatically). */
    val myDeviceId: String? = null,
    /** Handheld ids the user said this phone is not, so we don't suggest them again. */
    val notMyDevice: Set<String> = emptySet(),
) {
    fun padMap() = PadMap(activeControls(), controllerStyle)
    fun toneFor(style: ControllerStyle): ButtonTone = buttonTones[style] ?: ButtonTone.Color

    // Older versions stored Nintendo's layout as A/B and X/Y swapped. Nintendo-style pads report the printed letters, so
    // that old default is read as the plain default now.
    private fun activeControls(): Map<String, String> =
        if (controllerStyle == ControllerStyle.Nintendo && controls == legacyNintendoControls()) emptyMap() else controls

    /** True when the bindings differ from the defaults for the current controller style. */
    fun hasCustomControls(): Boolean =
        PadAction.entries.any { !padMap().isBound(it) } ||
            toOverrides(PadAction.entries.associateWith { padMap().button(it) }) != defaultControls(controllerStyle)


    /** Put every binding back to the default for the current controller style. */
    fun resetControls(): Settings = copy(controls = defaultControls(controllerStyle))

    /**
     * Switch controller style, keeping the user's bindings. Every style reports buttons by their printed letter (a
     * Nintendo-style pad sends A for its A button), so the defaults are the same everywhere: Select = A, Back = B,
     * Save = X, Search = Y. Only the names and pictures change.
     */
    fun withControllerStyle(style: ControllerStyle): Settings {
        val pad = padMap()
        val full = PadAction.entries.associateWith { a -> pad.button(a) }
        return copy(controllerStyle = style, controls = PadAction.entries.filter { !pad.isBound(it) }.associate { it.name to PadMap.UNBOUND } + toOverrides(full.filterKeys { pad.isBound(it) }))
    }
}

private val KEY_THEME = stringPreferencesKey("theme")
private val KEY_ANIM = booleanPreferencesKey("animated_bg")
private val KEY_ART = booleanPreferencesKey("bg_art")
private val KEY_GRID = stringPreferencesKey("grid_size")
private val KEY_GAMES_VIEW = stringPreferencesKey("games_view")
private val KEY_HANDHELDS_VIEW = stringPreferencesKey("handhelds_view")
private val KEY_COMPAT_VIEW = stringPreferencesKey("compat_view")
private val KEY_INSTALLED = stringSetPreferencesKey("installed_ports")
private val KEY_SETUP = booleanPreferencesKey("setup_done")
private val KEY_VIB = booleanPreferencesKey("vibration")
private val KEY_VIB_TARGET = stringPreferencesKey("vibration_target")
private val KEY_VIB_STRENGTH = floatPreferencesKey("vibration_strength")
private val KEY_STYLE = stringPreferencesKey("controller_style")
private val KEY_PAD = stringSetPreferencesKey("pad_map")
private val KEY_TONES = stringSetPreferencesKey("button_tones")
private val KEY_PREMIUM = booleanPreferencesKey("show_premium")
private val KEY_SUGGESTED = booleanPreferencesKey("show_suggested")
private val KEY_REJECTED = stringSetPreferencesKey("rejected_matches")
private val KEY_FAV_SYSTEMS = stringSetPreferencesKey("fav_systems")
private val KEY_FAV_GENRES = stringSetPreferencesKey("fav_genres")
private val KEY_FAV_PERSP = stringSetPreferencesKey("fav_perspectives")
private val KEY_DOCK_PORTRAIT = stringPreferencesKey("dock_portrait")
private val KEY_DOCK_LANDSCAPE = stringPreferencesKey("dock_landscape")
private val KEY_LIBRARY = stringPreferencesKey("library_view")
private val KEY_LAUNCH = stringPreferencesKey("launch_page")
private val KEY_DOCK_ORDER = stringPreferencesKey("dock_order")
private val KEY_POTATO = stringPreferencesKey("potato_mode")
private val KEY_COMPANION = booleanPreferencesKey("companion_screen")
// A new key for the new defaults: the old one was saved for everyone, picked or not, so it can't tell a choice from
// the old default.
private val KEY_SAVER = stringPreferencesKey("screensaver_style")
private val KEY_SAVER_TIMEOUT = intPreferencesKey("screensaver_timeout")
private val KEY_NOTCH = booleanPreferencesKey("notch_correction")
private val KEY_ULTRAWIDE = booleanPreferencesKey("ultrawide_view")
private val KEY_CUSTOM_GAMES = stringPreferencesKey("custom_games")
private val KEY_MY_DEVICE = stringPreferencesKey("my_device")
private val KEY_NOT_MY_DEVICE = stringSetPreferencesKey("not_my_device")

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    enumValues<E>().firstOrNull { it.name == this } ?: default

private fun Preferences.toSettings() = Settings(
    theme = this[KEY_THEME].toEnum(ThemeMode.Dark),
    animatedBackground = this[KEY_ANIM] ?: true,
    backgroundArt = this[KEY_ART] ?: true,
    gridSize = this[KEY_GRID].toEnum(GridSize.Comfortable),
    gamesView = this[KEY_GAMES_VIEW].toEnum(ViewMode.Grid),
    handheldsView = this[KEY_HANDHELDS_VIEW].toEnum(ViewMode.Grid),
    compatView = this[KEY_COMPAT_VIEW].toEnum(ViewMode.Grid),
    installed = (this[KEY_INSTALLED] ?: emptySet()).mapNotNull { e ->
        val i = e.indexOf('|')
        if (i > 0) e.substring(0, i) to e.substring(i + 1) else null
    }.toMap(),
    setupDone = this[KEY_SETUP] ?: false,
    vibration = this[KEY_VIB] ?: false,
    vibrationTarget = this[KEY_VIB_TARGET].toEnum(VibrationTarget.Device),
    vibrationStrength = this[KEY_VIB_STRENGTH] ?: 0.5f,
    controllerStyle = this[KEY_STYLE].toEnum(ControllerStyle.Xbox),
    buttonTones = (this[KEY_TONES] ?: emptySet()).mapNotNull { e ->
        val i = e.indexOf('|')
        val st = ControllerStyle.entries.firstOrNull { it.name == e.substring(0, i.coerceAtLeast(0)) }
        val tone = ButtonTone.entries.firstOrNull { it.name == e.substring(i + 1) }
        if (i > 0 && st != null && tone != null) st to tone else null
    }.toMap(),
    showPremium = this[KEY_PREMIUM] ?: true,
    showSuggested = this[KEY_SUGGESTED] ?: true,
    rejectedMatches = this[KEY_REJECTED] ?: emptySet(),
    favoriteSystems = this[KEY_FAV_SYSTEMS] ?: emptySet(),
    favoriteGenres = this[KEY_FAV_GENRES] ?: emptySet(),
    favoritePerspectives = this[KEY_FAV_PERSP] ?: emptySet(),
    dockPortrait = this[KEY_DOCK_PORTRAIT].toEnum(DockPosition.Bottom),
    dockLandscape = this[KEY_DOCK_LANDSCAPE].toEnum(DockPosition.Top),
    libraryView = this[KEY_LIBRARY].toEnum(LibraryView.CoverFlow),
    launchPage = this[KEY_LAUNCH]?.takeIf { it.isNotBlank() } ?: "Home",
    dockOrder = this[KEY_DOCK_ORDER]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
    potatoMode = this[KEY_POTATO].toEnum(PotatoMode.Auto),
    companionScreen = this[KEY_COMPANION],
    screensaver = this[KEY_SAVER]?.let { v -> ScreensaverStyle.entries.firstOrNull { it.name == v } }?.takeIf { it != ScreensaverStyle.Disabled },
    screensaverTimeout = this[KEY_SAVER_TIMEOUT] ?: (if (this[KEY_SAVER] == ScreensaverStyle.Disabled.name) 0 else null),
    notchCorrection = this[KEY_NOTCH] ?: false,
    ultrawide = this[KEY_ULTRAWIDE] ?: false,
    customGames = this[KEY_CUSTOM_GAMES]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
    myDeviceId = this[KEY_MY_DEVICE]?.takeIf { it.isNotBlank() },
    notMyDevice = this[KEY_NOT_MY_DEVICE] ?: emptySet(),
    controls = (this[KEY_PAD] ?: emptySet()).mapNotNull { e ->
        val i = e.indexOf('|')
        if (i > 0) e.substring(0, i) to e.substring(i + 1) else null
    }.toMap(),
)

/** Local, account-free app settings. */
class SettingsStore(private val context: Context) {
    val settings: Flow<Settings> = context.prefsStore.data.map { it.toSettings() }

    suspend fun update(transform: (Settings) -> Settings) {
        context.prefsStore.edit { p ->
            val s = transform(p.toSettings())
            p[KEY_THEME] = s.theme.name
            p[KEY_ANIM] = s.animatedBackground
            p[KEY_ART] = s.backgroundArt
            p[KEY_GRID] = s.gridSize.name
            p[KEY_GAMES_VIEW] = s.gamesView.name
            p[KEY_HANDHELDS_VIEW] = s.handheldsView.name
            p[KEY_COMPAT_VIEW] = s.compatView.name
            p[KEY_INSTALLED] = s.installed.map { (g, pkg) -> "$g|$pkg" }.toSet()
            p[KEY_SETUP] = s.setupDone
            p[KEY_VIB] = s.vibration
            p[KEY_VIB_TARGET] = s.vibrationTarget.name
            p[KEY_VIB_STRENGTH] = s.vibrationStrength
            p[KEY_STYLE] = s.controllerStyle.name
            p[KEY_TONES] = s.buttonTones.map { (st, t) -> "${st.name}|${t.name}" }.toSet()
            p[KEY_PAD] = s.controls.map { (a, b) -> "$a|$b" }.toSet()
            p[KEY_PREMIUM] = s.showPremium
            p[KEY_SUGGESTED] = s.showSuggested
            p[KEY_REJECTED] = s.rejectedMatches
            p[KEY_FAV_SYSTEMS] = s.favoriteSystems
            p[KEY_FAV_GENRES] = s.favoriteGenres
            p[KEY_FAV_PERSP] = s.favoritePerspectives
            p[KEY_DOCK_PORTRAIT] = s.dockPortrait.name
            p[KEY_DOCK_LANDSCAPE] = s.dockLandscape.name
            p[KEY_LIBRARY] = s.libraryView.name
            p[KEY_LAUNCH] = s.launchPage
            p[KEY_DOCK_ORDER] = s.dockOrder.joinToString(",")
            p[KEY_POTATO] = s.potatoMode.name
            s.companionScreen.let { if (it == null) p.remove(KEY_COMPANION) else p[KEY_COMPANION] = it }
            s.screensaver.let { if (it == null) p.remove(KEY_SAVER) else p[KEY_SAVER] = it.name }
            s.screensaverTimeout.let { if (it == null) p.remove(KEY_SAVER_TIMEOUT) else p[KEY_SAVER_TIMEOUT] = it }
            p[KEY_NOTCH] = s.notchCorrection
            p[KEY_ULTRAWIDE] = s.ultrawide
            p[KEY_CUSTOM_GAMES] = s.customGames.joinToString(",")
            p[KEY_MY_DEVICE] = s.myDeviceId ?: ""
            p[KEY_NOT_MY_DEVICE] = s.notMyDevice
        }
    }

    suspend fun current(): Settings = settings.first()

    /** Debug: wipes settings and saved games, so the setup window shows again. */
    suspend fun clearAll() {
        context.prefsStore.edit { it.clear() }
        context.getSharedPreferences("resume", Context.MODE_PRIVATE).edit().clear().apply()
    }
}

/** A/B and X/Y swapped (Nintendo's positions); every other button stays put. */
fun PadButton.nintendoMirror(): PadButton = when (this) {
    PadButton.A -> PadButton.B
    PadButton.B -> PadButton.A
    PadButton.X -> PadButton.Y
    PadButton.Y -> PadButton.X
    else -> this
}

/** Stored overrides for a style's default layout: none, as every style uses the same letters for the same jobs. */
@Suppress("UNUSED_PARAMETER")
fun defaultControls(style: ControllerStyle): Map<String, String> = emptyMap()

/** What older versions stored as the Nintendo default (A/B and X/Y swapped). */
internal fun legacyNintendoControls(): Map<String, String> =
    toOverrides(PadAction.entries.associateWith { it.default.nintendoMirror() })

/** Only the actions whose button differs from the Android default are stored. */
private fun toOverrides(full: Map<PadAction, PadButton>): Map<String, String> =
    full.filter { (a, b) -> b != a.default }.map { (a, b) -> a.name to b.name }.toMap()

/**
 * The screensaver timeout in seconds (0 = never). Until it's set: off on single-screen devices, a minute on dual-screen
 * ones (where it plays on the second screen).
 */
/** The screensaver style in use: the one picked, else Game Art in Potato Mode (lighter) and Cover Wall otherwise. */
fun Settings.saverStyle(potato: Boolean): ScreensaverStyle =
    screensaver ?: if (potato) ScreensaverStyle.GameArt else ScreensaverStyle.CoverWall

fun Settings.saverTimeout(dualScreen: Boolean): Int = screensaverTimeout ?: if (dualScreen) 60 else 0
