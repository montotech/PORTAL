package games.androidports.app.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.DeviceProfile
import games.androidports.app.formatStorage
import games.androidports.core.Game

/** How one requirement compares with this device. */
private enum class Fit { Ok, Warn, Fail, Unknown }

private data class ReqLine(val label: String, val need: String, val have: String?, val fit: Fit, val note: String? = null)

private fun ramGb(label: String?): Double? = label?.let { Regex("[0-9]+(\\.[0-9]+)?").find(it)?.value?.toDoubleOrNull() }

private fun androidVersion(v: String?): Double? = v?.let { Regex("^[0-9]+(\\.[0-9]+)?").find(it.trim())?.value?.toDoubleOrNull() }

/**
 * The device GPU in the same words as Softr's "Supported GPU Architectures" options (Adreno 600/700/800/G-Series,
 * Mali Utgard/Midgard/Bifrost/Valhall/5th Gen, PowerVR Rogue), or null when it can't be told.
 */
internal fun gpuArchitecture(gpu: String?, processor: String?): String? {
    val g = gpu?.lowercase().orEmpty()
    val chip = processor?.lowercase().orEmpty()
    // Snapdragon G-series handheld chips (G1/G2/G3 Gen x) carry their own Adreno line.
    if (Regex("\\bg[123]x? gen").containsMatchIn(chip)) return "Adreno G-Series"
    if ("adreno" in g) {
        val n = Regex("[0-9]{3}").find(g)?.value?.toIntOrNull() ?: return null
        return when (n / 100) { 6 -> "Adreno 600"; 7 -> "Adreno 700"; 8 -> "Adreno 800"; else -> null }
    }
    if ("powervr" in g) return "PowerVR Rogue"
    if ("mali" in g || "immortalis" in g) {
        if (Regex("mali-?4[0-9]{2}").containsMatchIn(g)) return "Mali Utgard"
        if (Regex("mali-?t").containsMatchIn(g)) return "Mali Midgard"
        val n = Regex("g([0-9]{2,3})").find(g)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return when (n) {
            31, 51, 52, 71, 72, 76 -> "Mali Bifrost"
            620, 720, 925 -> "Mali 5th Gen"
            else -> "Mali Valhall" // G57, G68, G77, G78, G310, G510, G610, G615, G710, G715
        }
    }
    return null
}

private fun linesFor(game: Game, device: DeviceProfile?): List<ReqLine> {
    val r = game.port.requirements
    val out = mutableListOf<ReqLine>()
    val haveRam = ramGb(device?.ram)
    val minRam = ramGb(r.minRam)
    val recRam = ramGb(r.recommendedRam)
    if (minRam != null || recRam != null) {
        val need = listOfNotNull(r.minRam?.let { "$it min" }, r.recommendedRam?.let { "$it recommended" }).joinToString(" · ")
        val fit = when {
            haveRam == null -> Fit.Unknown
            minRam != null && haveRam < minRam -> Fit.Fail
            recRam != null && haveRam < recRam -> Fit.Warn
            else -> Fit.Ok
        }
        val note = when (fit) {
            Fit.Fail -> "Less RAM than this port needs, so it will likely crash or not start."
            Fit.Warn -> "Below the recommended RAM, so expect stutters or lower settings."
            else -> null
        }
        out += ReqLine("RAM", need, device?.ram, fit, note)
    }
    r.storageGb?.takeIf { it > 0 }?.let { gb ->
        val free = device?.freeBytes
        val needBytes = (gb * 1_000_000_000).toLong()
        val fit = when {
            free == null -> Fit.Unknown
            free < needBytes -> Fit.Fail
            free < needBytes + 2_000_000_000L -> Fit.Warn
            else -> Fit.Ok
        }
        val note = when (fit) {
            Fit.Fail -> "Not enough free space. Free up ${formatStorage(needBytes - free!!)} or more first."
            Fit.Warn -> "Just enough free space."
            else -> null
        }
        out += ReqLine("Free space", (if (gb % 1.0 == 0.0) gb.toInt().toString() else gb.toString()) + " GB", free?.let { formatStorage(it) + " free" }, fit, note)
    }
    game.port.minAndroid?.takeIf { it.isNotBlank() && !it.contains("object", true) }?.let { min ->
        val have = androidVersion(Build.VERSION.RELEASE)
        val need = androidVersion(min)
        val fit = if (have == null || need == null) Fit.Unknown else if (have < need) Fit.Fail else Fit.Ok
        out += ReqLine("Android", "$min or newer", "Android ${Build.VERSION.RELEASE}", fit,
            if (fit == Fit.Fail) "This port needs a newer Android version than this device has." else null)
    }
    val arch = device?.let { gpuArchitecture(it.gpu, it.processor) }
    if (r.gpuArchitectures.isNotEmpty() || r.gpuKnownIssues.isNotEmpty()) {
        val fit = when {
            arch == null -> Fit.Unknown
            arch in r.gpuKnownIssues -> Fit.Warn
            r.gpuArchitectures.isNotEmpty() && arch !in r.gpuArchitectures -> Fit.Fail
            else -> Fit.Ok
        }
        val note = when (fit) {
            Fit.Warn -> "$arch GPUs have known issues with this port."
            Fit.Fail -> "Your GPU ($arch) isn't on the supported list, so it may not run."
            else -> null
        }
        val need = r.gpuArchitectures.joinToString(", ").ifBlank { "Most GPUs" }
        out += ReqLine("GPU", need, device?.gpu ?: arch, fit, note)
    }
    if (r.cpuArchitectures.isNotEmpty()) {
        val has64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        val has32 = Build.SUPPORTED_32_BIT_ABIS.isNotEmpty()
        val wants64 = r.cpuArchitectures.any { "64" in it }
        val wants32 = r.cpuArchitectures.any { "32" in it }
        val ok = (wants64 && has64) || (wants32 && has32) || (!wants64 && !wants32)
        out += ReqLine("CPU", r.cpuArchitectures.joinToString(", "), listOfNotNull(if (has64) "64-bit" else null, if (has32) "32-bit" else null).joinToString(" + "),
            if (ok) Fit.Ok else Fit.Fail, if (ok) null else "This port is built for a CPU type this device doesn't support.")
    }
    return out
}

/** The port's requirements from Softr, each checked against this device, with warnings where it falls short. */
@Composable
fun RequirementsCard(game: Game, device: DeviceProfile?) {
    val lines = remember(game, device) { linesFor(game, device) }
    if (lines.isEmpty()) return
    val worst = when {
        lines.any { it.fit == Fit.Fail } -> Fit.Fail
        lines.any { it.fit == Fit.Warn } -> Fit.Warn
        lines.all { it.fit == Fit.Unknown } -> Fit.Unknown
        else -> Fit.Ok
    }
    val good = Good
    val bad = Pink
    fun tint(f: Fit) = when (f) { Fit.Ok -> good; Fit.Warn -> SiteAmber; Fit.Fail -> bad; Fit.Unknown -> Color.Gray }
    val headTint = tint(worst)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(headTint.copy(alpha = 0.16f), SitePurple.copy(alpha = 0.10f))))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("REQUIREMENTS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft, modifier = Modifier.weight(1f))
            val verdict = when (worst) {
                Fit.Ok -> "Your device meets these"
                Fit.Warn -> "Might struggle"
                Fit.Fail -> "Likely won't run well"
                Fit.Unknown -> "Couldn't check this device"
            }
            Text(
                verdict, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = headTint,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(headTint.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        lines.forEach { l ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val t = tint(l.fit)
                Box(Modifier.padding(top = 1.dp).size(20.dp).clip(RoundedCornerShape(50)).background(t.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Text(when (l.fit) { Fit.Ok -> "✓"; Fit.Warn -> "!"; Fit.Fail -> "✕"; Fit.Unknown -> "–" }, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = t)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(l.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(l.need, fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
                    }
                    l.have?.takeIf { it.isNotBlank() }?.let { Text("This device: $it", fontSize = 11.5.sp, color = Muted) }
                    l.note?.let { Text(it, fontSize = 12.sp, color = t, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
