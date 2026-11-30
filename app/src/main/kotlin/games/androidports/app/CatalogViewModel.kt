package games.androidports.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import games.androidports.core.Catalog
import games.androidports.core.CatalogRepository
import games.androidports.core.CompatFilter
import games.androidports.core.GameFilter
import games.androidports.core.HandheldFilter
import games.androidports.core.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val catalog: Catalog? = null,
    val syncing: Boolean = false,
    /** Non-null when the last sync failed. The cached catalog (if any) is still shown. */
    val syncError: String? = null,
    val filter: GameFilter = GameFilter(sort = games.androidports.core.GameSort.Recent),
    val favorites: Set<String> = emptySet(),
    val handheldFilter: HandheldFilter = HandheldFilter(),
    val compatFilter: CompatFilter = CompatFilter(),
    val settings: Settings = Settings(),
    /** False until the saved settings have been read (so the setup window doesn't flash up before we know it's done). */
    val settingsLoaded: Boolean = false,
)

class CatalogViewModel(
    private val repository: CatalogRepository,
    private val favoritesStore: FavoritesStore,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            favoritesStore.favorites.collect { favs -> _state.update { it.copy(favorites = favs) } }
        }
        viewModelScope.launch {
            settingsStore.settings.collect { st -> _state.update { it.copy(settings = st, settingsLoaded = true) } }
        }
        viewModelScope.launch {
            // Show the saved catalog instantly, then refresh in the background.
            val cached = withContext(Dispatchers.IO) { repository.loadCached() }
            if (cached != null) _state.update { it.copy(catalog = cached) }
            refresh()
        }
    }

    /** When the catalog was last checked against the server (elapsed time, so clock changes don't matter). */
    private var lastSync = 0L

    /** Checks for a newer catalog if the last check is more than [maxAgeMs] old (the app coming back to the front). */
    fun refreshIfStale(maxAgeMs: Long = 3 * 60 * 60_000L) {
        if (lastSync != 0L && android.os.SystemClock.elapsedRealtime() - lastSync < maxAgeMs) return
        refresh()
    }

    fun refresh() {
        if (_state.value.syncing) return
        lastSync = android.os.SystemClock.elapsedRealtime()
        _state.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val known = _state.value.catalog
            val result = withContext(Dispatchers.IO) { repository.sync(known) }
            _state.update { s ->
                when (result) {
                    is SyncResult.Failed -> s.copy(
                        syncing = false,
                        catalog = result.catalog ?: s.catalog,
                        syncError = if (result.catalog != null) "Offline. Showing your saved list." else "Couldn't load the game list. Check your connection.",
                    )
                    is SyncResult.UpToDate -> s.copy(syncing = false, catalog = result.catalog, syncError = null)
                    is SyncResult.Updated -> s.copy(syncing = false, catalog = result.catalog, syncError = null)
                }
            }
        }
    }

    fun setFilter(transform: (GameFilter) -> GameFilter) = _state.update { it.copy(filter = transform(it.filter)) }

    fun setHandheldFilter(transform: (HandheldFilter) -> HandheldFilter) = _state.update { it.copy(handheldFilter = transform(it.handheldFilter)) }

    fun setCompatFilter(transform: (CompatFilter) -> CompatFilter) = _state.update { it.copy(compatFilter = transform(it.compatFilter)) }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    /** Debug: clear everything stored on the device and start over with the setup window. */
    fun resetAll() {
        viewModelScope.launch {
            settingsStore.clearAll()
            _state.update { it.copy(filter = GameFilter(sort = games.androidports.core.GameSort.Recent), handheldFilter = HandheldFilter(), compatFilter = CompatFilter()) }
        }
    }

    fun toggleFavorite(gameId: String) {
        viewModelScope.launch { favoritesStore.toggle(gameId) }
    }
}
