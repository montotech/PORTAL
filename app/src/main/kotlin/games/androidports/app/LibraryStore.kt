package games.androidports.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Library extras kept on the device: installed ports starred as favourites, and when each installed app was last
 * launched from Portal (for Recently Played). Recently played is stored by package, so it works from any Play button.
 */
object LibraryStore {
    private const val PREFS = "library"
    private var loaded = false

    /** Game ids starred in the Library. */
    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Package name -> last launch time (ms). */
    var played by mutableStateOf<Map<String, Long>>(emptyMap())
        private set

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        favorites = p.getStringSet("favorites", emptySet())!!.toSet()
        played = p.getString("played", "").orEmpty().lines().mapNotNull { l ->
            val i = l.lastIndexOf('\t')
            if (i <= 0) null else l.substring(0, i) to (l.substring(i + 1).toLongOrNull() ?: return@mapNotNull null)
        }.toMap()
    }

    fun toggleFavorite(c: Context, gameId: String) {
        load(c)
        favorites = if (gameId in favorites) favorites - gameId else favorites + gameId
        prefs(c).edit().putStringSet("favorites", favorites).apply()
    }

    fun notePlayed(c: Context, pkg: String) {
        load(c)
        played = (played + (pkg to System.currentTimeMillis())).entries.sortedByDescending { it.value }.take(50).associate { it.key to it.value }
        prefs(c).edit().putString("played", played.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    }
}
