package games.androidports.app

import android.content.Context
import androidx.compose.runtime.mutableStateListOf

/**
 * "Your Recent Hand": the ports most recently opened on their own page, newest first (like the website's rail).
 * Kept on the device.
 */
object RecentHand {
    private const val MAX = 20
    private const val PREFS = "recent_hand"
    val ids = mutableStateListOf<String>()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("ids", null).orEmpty()
        ids.clear()
        ids.addAll(saved.split(',').filter { it.isNotBlank() }.take(MAX))
    }

    fun add(context: Context, gameId: String) {
        load(context)
        if (ids.firstOrNull() == gameId) return
        ids.remove(gameId)
        ids.add(0, gameId)
        while (ids.size > MAX) ids.removeAt(ids.lastIndex)
        save(context)
    }

    fun clear(context: Context) {
        ids.clear()
        save(context)
    }

    private fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("ids", ids.joinToString(",")).apply()
    }
}
