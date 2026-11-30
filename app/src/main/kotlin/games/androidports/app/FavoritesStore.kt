package games.androidports.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val Context.prefsStore: DataStore<Preferences> by preferencesDataStore(name = "prefs")

/** Local-only favorites (no account), keyed by catalog game id. */
class FavoritesStore(private val context: Context) {
    private val key = stringSetPreferencesKey("favorites")

    val favorites: Flow<Set<String>> = context.prefsStore.data.map { it[key] ?: emptySet() }

    suspend fun toggle(gameId: String) {
        context.prefsStore.edit { prefs ->
            val current = prefs[key] ?: emptySet()
            prefs[key] = if (gameId in current) current - gameId else current + gameId
        }
    }
}
