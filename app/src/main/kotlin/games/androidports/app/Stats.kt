package games.androidports.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Anonymous Statistics (Settings › Advanced; on by default). While it's on, the app shares
 * small, anonymous facts that make PORTAL better for everyone. Today that's one thing: when a port installed from its
 * GitHub release turns out to be a given Android app id, so every copy of PORTAL can recognise that port for certain.
 * Nothing about the person or the device is sent: just the port, the app id, and the release file and version.
 */
object Stats {
    private const val PREFS = "stats"
    private const val KEY_ON = "anonymous"
    private const val KEY_SENT = "sent_packages"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Whether sharing is on. Kept in its own small file (not the settings store) so background work can read it. */
    var enabled by mutableStateOf(true)
        private set

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) { enabled = prefs(context).getBoolean(KEY_ON, true) }

    fun set(context: Context, on: Boolean) {
        enabled = on
        prefs(context).edit().putBoolean(KEY_ON, on).apply()
    }

    /**
     * The port for [gameId] was installed from its release and is the app [packageName]. Sent once per game and app id
     * (a reinstall or update of the same app sends nothing again), only while sharing is on, and quietly: a failure
     * is only logged, and it's tried again the next time that port is installed.
     */
    fun reportPackage(context: Context, gameId: String, packageName: String, releaseFile: String?, releaseVersion: String?) {
        if (!enabled) return
        val app = context.applicationContext
        val key = "$gameId|$packageName"
        val sent = prefs(app).getStringSet(KEY_SENT, emptySet()).orEmpty()
        if (key in sent) return
        val client = (app as? App)?.submissions ?: return
        scope.launch {
            client.sendPackage(gameId, packageName, releaseFile.orEmpty(), releaseVersion.orEmpty())
                .onSuccess {
                    val now = prefs(app).getStringSet(KEY_SENT, emptySet()).orEmpty()
                    prefs(app).edit().putStringSet(KEY_SENT, now + key).apply()
                    AppLog.i("Stats", "Shared app id for $gameId: $packageName")
                }
                .onFailure { AppLog.w("Stats", "Couldn't share app id for $gameId: ${it.message}") }
        }
    }
}
