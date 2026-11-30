package games.androidports.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * The exact driver zip for this GPU, looked up on GitHub once a day (until then, or offline, the last known files):
 * - StevenMXZ/Adreno-Tools-Drivers: "Turnip_Gen8_V…" for Adreno 8xx, "Turnip_v….zip" for Adreno 7xx, and its
 *   "-Oneui" build for Samsung phones (fixes tearing on One UI).
 * - AlexSanz0902/turnip-sd865-z: Turnip tuned for Adreno 6xx (Snapdragon 845, 855, 865, 870, 888…).
 * - FristOneRR/FristOneRR-Panvk-Driver: PanVK (Vulkan) for Mali Bifrost / Valhall (G52, G57, G68, G71, G72, G76, G77, G78).
 */
object TurnipDrivers {
    const val REPO = "StevenMXZ/Adreno-Tools-Drivers"
    const val A6XX_REPO = "AlexSanz0902/turnip-sd865-z"
    const val PANVK_REPO = "FristOneRR/FristOneRR-Panvk-Driver"
    private const val PREFS = "turnip_drivers"
    private const val DAY = 24 * 60 * 60_000L

    enum class Kind(val repo: String) { Gen8(REPO), A6A7(REPO), OneUi(REPO), A6xx(A6XX_REPO), PanVk(PANVK_REPO) }

    data class Pick(val fileName: String, val url: String)

    // Known-good files, used until GitHub has been checked. For the other two repos (no file known yet) the link opens
    // their latest release page.
    private val fallback = mapOf(
        Kind.Gen8 to Pick("Turnip_Gen8_V38.zip", "https://github.com/$REPO/releases/download/v27.0.0-R1/Turnip_Gen8_V38.zip"),
        Kind.A6A7 to Pick("Turnip_v27.0.0-R1.zip", "https://github.com/$REPO/releases/download/v27.0.0-R1/Turnip_v27.0.0-R1.zip"),
        Kind.OneUi to Pick("Turnip_v27.0.0-R1-Oneui.zip", "https://github.com/$REPO/releases/download/v27.0.0-R1/Turnip_v27.0.0-R1-Oneui.zip"),
        Kind.A6xx to Pick("Turnip SD865-Z", "https://github.com/$A6XX_REPO/releases/latest"),
        Kind.PanVk to Pick("FristOneRR PanVK", "https://github.com/$PANVK_REPO/releases/latest"),
    )

    /** Latest picks; observed by the UI so a fresher file name shows up once GitHub answers. */
    var picks by mutableStateOf(fallback)
        private set

    fun pick(kind: Kind): Pick = picks[kind] ?: fallback.getValue(kind)

    private fun matches(kind: Kind, name: String): Boolean {
        val n = name.lowercase()
        if (!n.endsWith(".zip")) return false
        return when (kind) {
            Kind.Gen8 -> n.startsWith("turnip") && "gen8" in n && "patch" !in n
            Kind.A6A7 -> n.startsWith("turnip") && "gen8" !in n && "oneui" !in n
            Kind.OneUi -> n.startsWith("turnip") && "gen8" !in n && "oneui" in n
            // Their own repos: the release's driver zip (not a source archive).
            Kind.A6xx, Kind.PanVk -> "source" !in n && "src" !in n
        }
    }

    /** Loads the saved picks, then checks GitHub if the last check is more than a day old. */
    suspend fun refresh(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = Kind.entries.mapNotNull { k ->
            val name = prefs.getString("${k.name}.name", null)
            val url = prefs.getString("${k.name}.url", null)
            if (name != null && url != null) k to Pick(name, url) else null
        }.toMap()
        if (saved.isNotEmpty()) picks = fallback + saved
        if (System.currentTimeMillis() - prefs.getLong("checked2", 0L) < DAY) return
        val found = runCatching {
            withContext(Dispatchers.IO) {
                val client = Http.with(10, 15)
                val out = HashMap<Kind, Pick>()
                for ((repo, kinds) in Kind.entries.groupBy { it.repo }) {
                    runCatching {
                        val req = Request.Builder().url("https://api.github.com/repos/$repo/releases?per_page=12")
                            .header("Accept", "application/vnd.github+json").build()
                        client.newCall(req).execute().use { res ->
                            if (!res.isSuccessful) return@use
                            val arr = JSONArray(res.body?.string().orEmpty())
                            // Releases come newest first: the first file that fits each kind wins.
                            for (i in 0 until arr.length()) {
                                val rel = arr.getJSONObject(i)
                                if (rel.optBoolean("draft")) continue
                                val assets = rel.optJSONArray("assets") ?: continue
                                for (j in 0 until assets.length()) {
                                    val a = assets.getJSONObject(j)
                                    val name = a.optString("name")
                                    val url = a.optString("browser_download_url")
                                    kinds.filter { it !in out && matches(it, name) }.forEach { out[it] = Pick(name, url) }
                                }
                                if (kinds.all { it in out }) break
                            }
                        }
                    }
                }
                out
            }
        }.getOrNull().orEmpty()
        if (found.isNotEmpty()) {
            picks = fallback + saved + found
            prefs.edit().apply {
                found.forEach { (k, p) -> putString("${k.name}.name", p.fileName); putString("${k.name}.url", p.url) }
                putLong("checked2", System.currentTimeMillis())
            }.apply()
        }
    }
}
