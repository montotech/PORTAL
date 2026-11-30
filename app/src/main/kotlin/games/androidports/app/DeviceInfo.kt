package games.androidports.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import games.androidports.core.Catalog
import games.androidports.core.DeviceMatch
import games.androidports.core.Handheld
import games.androidports.core.foldForSearch

/** What we can tell about the device the app is running on. Best effort: Android doesn't expose a marketing chip name. */
data class DeviceProfile(
    val name: String,
    val handheld: Handheld?,
    val processor: String?,
    val ram: String?,
    /** GPU name as the driver reports it (e.g. "Adreno (TM) 740"), or the known handheld's GPU. */
    val gpu: String? = null,
    /** Free internal storage in bytes, when it could be read. */
    val freeBytes: Long? = null,
    val totalBytes: Long? = null,
) {
    fun toMatch() = DeviceMatch(processor?.let { listOf(foldForSearch(it)) } ?: emptyList(), ram)
}

/** Chip codes (Build.SOC_MODEL) and platform names (Build.BOARD) mapped to the names reports use. */
private val SOC_NAMES = mapOf(
    "sm8750" to "Snapdragon 8 Elite", "sun" to "Snapdragon 8 Elite",
    "sm8650" to "Snapdragon 8 Gen 3", "pineapple" to "Snapdragon 8 Gen 3",
    "sm8635" to "Snapdragon 8s Gen 3",
    "sm8550" to "Snapdragon 8 Gen 2", "kalama" to "Snapdragon 8 Gen 2",
    "sm8475" to "Snapdragon 8+ Gen 1", "cape" to "Snapdragon 8+ Gen 1",
    "sm8450" to "Snapdragon 8 Gen 1", "taro" to "Snapdragon 8 Gen 1",
    "sm8350" to "Snapdragon 888", "lahaina" to "Snapdragon 888",
    "sm8250" to "Snapdragon 865", "kona" to "Snapdragon 865",
    "sm8150" to "Snapdragon 855", "msmnile" to "Snapdragon 855",
    "sm7675" to "Snapdragon 7+ Gen 3",
    "sm7550" to "Snapdragon 7 Gen 3",
    "sm7475" to "Snapdragon 7+ Gen 2",
    "sm7435" to "Snapdragon 7s Gen 2",
    "sm7325" to "Snapdragon 778G",
    "sm6375" to "Snapdragon 695",
    "mt6991" to "Dimensity 9400",
    "mt6989" to "Dimensity 9300",
    "mt6985" to "Dimensity 9200",
    "mt6983" to "Dimensity 9000",
    "mt6897" to "Dimensity 8300",
    "mt6895" to "Dimensity 8100",
    // Allwinner reports its platform name ("sun50iw10p1" is the A133 / A133P family), Rockchip its chip.
    "sun50iw10p1" to "A133P", "sun50iw10" to "A133P", "a133" to "A133P", "a133p" to "A133P",
    "rk3566" to "RK3566", "rk3568" to "RK3568", "rk3326" to "RK3326", "rk3588" to "RK3588", "rk3588s" to "RK3588S",
)

private val RAM_STEPS = listOf(1, 2, 3, 4, 6, 8, 12, 16, 24, 32)

fun Context.detectDevice(catalog: Catalog?): DeviceProfile {
    val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = Build.MODEL.orEmpty()
    val full = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()

    // Names are compared with spaces, dashes and punctuation removed ("Retroid Pocket 6", "RetroidPocket6" and
    // "Retroid-Pocket 6" are the same). Makers report their devices in different ways (some with the maker name
    // in front, some with a different company name, some with only the model), so each of those is tried.
    fun key(x: String) = foldForSearch(x).filter { it.isLetterOrDigit() }
    val names = listOf(full, model, "$maker $model", Build.DEVICE.orEmpty(), Build.PRODUCT.orEmpty())
        .map(::key).filter { it.length >= 3 }.distinct()
    val known = catalog?.handhelds?.let { list ->
        list.firstOrNull { h -> key(h.name) in names || h.model?.let { m -> key(m).let { it.length >= 3 && it in names } } == true }
            // The reported name ends with the catalog's name, or the other way round ("Moorechip Retroid Pocket 6").
            ?: list.filter { h ->
                val n = key(h.name)
                n.length >= 6 && names.any { it.endsWith(n) || n.endsWith(it) && it.length >= 6 }
            }.maxByOrNull { it.name.length }
    }

    // Chip: a known handheld's own chipset wins; otherwise translate the SoC code.
    val socCodes = buildList {
        if (Build.VERSION.SDK_INT >= 31) add(Build.SOC_MODEL.orEmpty())
        add(Build.BOARD.orEmpty())
        add(Build.HARDWARE.orEmpty())
    }.map { it.lowercase().trim() }.filter { it.isNotBlank() && it != "unknown" }
    val processor = known?.chipsets?.firstOrNull()?.name
        ?: socCodes.firstNotNullOfOrNull { SOC_NAMES[it] }
        // Some budget handhelds name the chip in place of a model ("QUAD-CORE A133 aw4" on the MagicX Mini Zero 28,
        // and likely its A133 siblings): read the chip from there.
        ?: listOf(Build.MODEL, Build.DEVICE, Build.PRODUCT).firstNotNullOfOrNull { n ->
            Regex("""\b(a133p?|rk3326|rk3566|rk3568|rk3588s?)\b""", RegexOption.IGNORE_CASE).find(n.orEmpty())?.value?.lowercase()?.let { SOC_NAMES[it] }
        }

    // RAM: round what Android reports up to the nearest size phones are sold with.
    val info = ActivityManager.MemoryInfo()
    (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
    val gb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
    val ram = RAM_STEPS.firstOrNull { it >= gb }?.let { "${it}GB" }

    val gpu = (GPU_NAME ?: known?.gpu)?.replace(" (TM)", "™")?.replace("(TM)", "™")
    val stat = runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path) }.getOrNull()

    return DeviceProfile(known?.name ?: full, known, processor, ram, gpu, stat?.availableBytes, stat?.totalBytes)
}

/** The GPU name, asked for once per app run (it never changes). */
private val GPU_NAME: String? by lazy { readGpuRenderer() }

/** Ask OpenGL for the GPU name using a tiny off-screen context. Returns null if anything fails. */
private fun readGpuRenderer(): String? = runCatching {
    val display = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY)
    val version = IntArray(2)
    if (!android.opengl.EGL14.eglInitialize(display, version, 0, version, 1)) return@runCatching null
    try {
        val attribs = intArrayOf(
            android.opengl.EGL14.EGL_RENDERABLE_TYPE, android.opengl.EGL14.EGL_OPENGL_ES2_BIT,
            android.opengl.EGL14.EGL_SURFACE_TYPE, android.opengl.EGL14.EGL_PBUFFER_BIT,
            android.opengl.EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        if (!android.opengl.EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) return@runCatching null
        val ctx = android.opengl.EGL14.eglCreateContext(
            display, configs[0], android.opengl.EGL14.EGL_NO_CONTEXT,
            intArrayOf(android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE), 0,
        )
        val surface = android.opengl.EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(android.opengl.EGL14.EGL_WIDTH, 1, android.opengl.EGL14.EGL_HEIGHT, 1, android.opengl.EGL14.EGL_NONE), 0,
        )
        android.opengl.EGL14.eglMakeCurrent(display, surface, surface, ctx)
        val renderer = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER)
        android.opengl.EGL14.eglMakeCurrent(display, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_CONTEXT)
        android.opengl.EGL14.eglDestroySurface(display, surface)
        android.opengl.EGL14.eglDestroyContext(display, ctx)
        renderer?.takeIf { it.isNotBlank() }
    } finally {
        android.opengl.EGL14.eglTerminate(display)
    }
}.getOrNull()

/** "Adreno (TM) 740" and "Adreno 740" both become "adreno 740", so a phone's GPU can be matched to a catalog handheld's. */
fun gpuKey(name: String?): String? {
    val n = name?.lowercase() ?: return null
    val family = listOf("adreno", "mali", "powervr", "xclipse", "immortalis", "maleoon").firstOrNull { it in n } ?: return null
    val model = Regex("[0-9]{2,4}").find(n)?.value ?: return family
    return "$family $model"
}

fun formatStorage(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return if (gb >= 100) "%.0f GB".format(gb) else "%.1f GB".format(gb)
}

/**
 * A driver suggestion for this device's GPU. [url] is where the user can download it themselves; the app installs
 * nothing. [altLabel]/[altUrl] is a second choice, shown as the alternate driver.
 */
data class DriverTip(
    val headline: String,
    val body: String,
    val linkLabel: String?,
    val url: String?,
    val altLabel: String? = null,
    val altUrl: String? = null,
)

/** A named driver and where to get it. */
private class Drv(val name: String, val url: String)

private val K11_V24_R9 = Drv("Turnip v24.3.0 R9v2", "https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v24.3.0_r9")
private val STEVEN_V27 = Drv("Turnip_v27.0.0-R1.zip", "https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases/download/v27.0.0-R1/Turnip_v27.0.0-R1.zip")
private val MR_PURPLE_T24 = Drv("Mr Purple T24", "https://github.com/MrPurple666/purple-turnip/releases/tag/vturnip_mrpurple_T24-toasted.adpkg")
private val MR_PURPLE_T30 = Drv("Mr Purple T30", "https://github.com/MrPurple666/purple-turnip/releases/tag/vturnip_mrpurple_T30-toasted.adpkg")
private val ARMSX2_TURNIP = Drv("ARMSX2 Turnip", "https://github.com/bmdhacks/armsx2-turnip")
private val BALEMUNI_APEX = Drv("Balemuni Apex", "https://github.com/Balemuni/Balemunis-Aurora/releases")
private val K11_V26_R7 = Drv("K11MCH1 Turnip v26.0.0 R7", "https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v26.0.0-rc07")
private val QCOM_V819 = Drv("Qualcomm Driver v819.1", "https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v819.1")
private val FAUX_TURNIP = Drv("Turnip Faux123 v1.2.5", "https://github.com/faux123/turnip-faux123-driver/releases")
private val TURNIP_DUO = Drv("Turnip Duo v5.1", "https://github.com/sherft2607/turnip-adreno722-duo/releases")

/**
 * Drivers per Adreno GPU (from Joey's Retro Handhelds' per-chip recommendations; Snapdragon 865 puts SD865-Z first):
 * the first is the recommendation, the second (if any) the alternate. Turnip SD865-Z and the Gen8 build come from
 * [TurnipDrivers], which keeps their newest file name and link up to date.
 */
private fun adrenoDrivers(model: String): List<Drv>? {
    fun live(kind: TurnipDrivers.Kind) = TurnipDrivers.pick(kind).let { Drv(it.fileName, it.url) }
    return when (model) {
        "a12" -> listOf(QCOM_V819)
        "630" -> listOf(MR_PURPLE_T24, STEVEN_V27)
        "650" -> listOf(live(TurnipDrivers.Kind.A6xx), ARMSX2_TURNIP)
        "660" -> listOf(ARMSX2_TURNIP, K11_V24_R9)
        "722" -> listOf(FAUX_TURNIP, TURNIP_DUO)
        "740" -> listOf(BALEMUNI_APEX, MR_PURPLE_T30)
        "750" -> listOf(BALEMUNI_APEX, ARMSX2_TURNIP)
        "a32", "a33" -> listOf(K11_V26_R7, MR_PURPLE_T30)
        "830" -> listOf(live(TurnipDrivers.Kind.Gen8), ARMSX2_TURNIP)
        "840" -> listOf(live(TurnipDrivers.Kind.Gen8))
        else -> null
    }
}

/** The Adreno model ("650", "740", "a32"…) from the GPU name, or from the Snapdragon chip when the GPU wasn't named. */
private fun adrenoModel(gpu: String, chip: String): String? {
    Regex("adreno[^0-9a-z]*(?:tm[^0-9a-z]*)?(a?[0-9]{2,3})").find(gpu)?.groupValues?.get(1)?.let { return it }
    val c = chip.replace(Regex("\\s+"), " ")
    return when {
        "8 elite gen 5" in c || "8 elite 2" in c -> "840"
        "8 elite" in c -> "830"
        "g3x gen 2" in c || "g3 gen 3" in c -> "a32"
        "g1 gen 2" in c -> "a12"
        "8 gen 3" in c -> "750"
        "8 gen 2" in c -> "740"
        "7 gen 4" in c -> "722"
        Regex("(?<![0-9])(865|870)(?![0-9])").containsMatchIn(c) -> "650"
        Regex("(?<![0-9])888(?![0-9])").containsMatchIn(c) -> "660"
        Regex("(?<![0-9])845(?![0-9])").containsMatchIn(c) -> "630"
        else -> null
    }
}

const val TURNIP_RELEASES = "https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases"

/**
 * Best guess at the GPU family from the chip name (Snapdragon = Adreno, most others = Mali/PowerVR), falling back to the
 * board name. Returns null when we can't tell.
 */
fun DeviceProfile.driverTip(): DriverTip? {
    val chip = (processor ?: "").lowercase()
    val hw = (android.os.Build.HARDWARE + " " + android.os.Build.BOARD).lowercase()
    val g = (gpu ?: "").lowercase()
    val adreno = "adreno" in g || "snapdragon" in chip || (chip.isEmpty() && g.isEmpty() && ("qcom" in hw || "sm8" in hw || "sm7" in hw))
    val other = listOf("mali", "powervr", "xclipse", "immortalis", "maleoon").any { it in g } ||
        listOf("dimensity", "exynos", "tensor", "helio", "unisoc", "kirin").any { it in chip } || "mt6" in hw
    // Mali GPUs the PanVK build supports (Bifrost G52/G71/G72/G76, Valhall G57/G68/G77/G78).
    val panvk = Regex("mali[^a-z0-9]*g(52|57|68|71|72|76|77|78)(?![0-9])").containsMatchIn(g)
    return when {
        adreno -> {
            // Which build: Adreno 8xx needs the Gen8 build; 6xx the SD865-Z build; 7xx the standard one (One UI on Samsung).
            val gen = Regex("adreno[^0-9]*([0-9])[0-9]{2}").find(g)?.groupValues?.get(1)?.toIntOrNull()
                ?: when {
                    // No GPU name: tell by the Snapdragon model (8 Elite and newer use Adreno 8xx; 845–888 use 6xx).
                    "elite" in chip || "8 gen 4" in chip || "8 gen 5" in chip || "sm8750" in hw || "sm8850" in hw -> 8
                    Regex("(?<![0-9])(845|855|860|865|870|888|778|780|750g|765|768|732|730)(?![0-9])").containsMatchIn(chip) ||
                        listOf("sdm845", "sm8150", "sm8250", "sm8350", "kona", "lahaina", "msmnile").any { it in hw } -> 6
                    else -> null
                }
            // A GPU with its own picks: the recommended driver, plus an alternate when there's a second one.
            val gpuLabel = (gpu ?: processor ?: "Adreno GPU").replace(" (TM)", "™").replace("(TM)", "™")
            adrenoModel(g, chip)?.let(::adrenoDrivers)?.let { list ->
                val main = list[0]
                val alt = list.getOrNull(1)
                return DriverTip(
                    "Recommended driver: ${main.name}",
                    "Recommended for your $gpuLabel" + (if (alt != null) ", with ${alt.name} as an alternate if a game runs better with it" else "") +
                        ". Tap to download, then load it into supported ports.",
                    main.name, main.url, alt?.name, alt?.url,
                )
            }
            val samsung = android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)
            val kind = when {
                gen == 8 -> TurnipDrivers.Kind.Gen8
                gen == 6 -> TurnipDrivers.Kind.A6xx
                samsung -> TurnipDrivers.Kind.OneUi
                else -> TurnipDrivers.Kind.A6A7
            }
            val pick = TurnipDrivers.pick(kind)
            val gpuName = (gpu ?: processor ?: "Adreno GPU").replace(" (TM)", "™").replace("(TM)", "™")
            val why = when (kind) {
                TurnipDrivers.Kind.Gen8 -> "the Gen8 build, made for Adreno 8xx GPUs like yours"
                TurnipDrivers.Kind.A6xx -> "the SD865-Z build of Turnip, tuned for Adreno 6xx GPUs like yours"
                TurnipDrivers.Kind.OneUi -> "the One UI build of Turnip for Adreno 7xx on Samsung phones"
                else -> "the standard Turnip build for Adreno 7xx GPUs like yours"
            }
            DriverTip(
                "Recommended driver: ${pick.fileName}",
                "Your $gpuName works best with $why. Tap to download the zip, then load it into supported ports.",
                pick.fileName, pick.url,
            )
        }
        panvk -> {
            val pick = TurnipDrivers.pick(TurnipDrivers.Kind.PanVk)
            val gpuName = (gpu ?: "Mali GPU").replace(" (TM)", "™").replace("(TM)", "™")
            DriverTip(
                "Recommended driver: ${pick.fileName}",
                "Your $gpuName works best with FristOneRR's PanVK driver for Mali GPUs. Tap to download it, then load it into supported ports.",
                pick.fileName, pick.url,
            )
        }
        other -> DriverTip(
            "Recommended driver: stock",
            "Your ${processor ?: "chip"} uses a GPU that custom drivers don't support yet, so stick with the system driver.",
            null, null,
        )
        else -> null
    }
}

/** This profile, but as the given catalog handheld (the user confirmed that's what this phone is). */
fun DeviceProfile.asHandheld(h: Handheld): DeviceProfile = copy(
    name = h.name,
    handheld = h,
    processor = h.chipsets.firstOrNull()?.name ?: processor,
    gpu = gpu ?: h.gpu,
)

/**
 * Best guess at which catalog handheld this phone is, when it wasn't recognised by name: scores the phone's maker and
 * model words against each handheld's name and model, plus its chip and RAM. Returns null unless one stands out.
 */
fun Context.suggestHandheld(catalog: Catalog, profile: DeviceProfile, skip: Set<String>): Handheld? {
    if (profile.handheld != null) return null
    val words = foldForSearch("${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL} ${Build.PRODUCT} ${Build.DEVICE}")
        .split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
    val chip = profile.processor?.let(::foldForSearch)
    // The screen's shape: long side over short side, and whether it's wider than tall when held the normal way. Many
    // budget handhelds share a chip and RAM (MagicX alone has three A133P / 2 GB models), and some don't put their own
    // name in Android's device info, so this is what tells them apart.
    val (screenRatio, landscapePanel) = runCatching {
        val wm = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        @Suppress("DEPRECATION") val display = wm.defaultDisplay
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") display.getRealMetrics(m)
        val rotated = display.rotation == android.view.Surface.ROTATION_90 || display.rotation == android.view.Surface.ROTATION_270
        val w = if (rotated) m.heightPixels else m.widthPixels
        val h = if (rotated) m.widthPixels else m.heightPixels
        (maxOf(w, h).toFloat() / minOf(w, h).coerceAtLeast(1)) to (w > h)
    }.getOrDefault(0f to true)
    fun ratioOf(label: String?): Float? = label?.split(':')?.mapNotNull { it.trim().toFloatOrNull() }
        ?.takeIf { it.size == 2 && it.all { v -> v > 0f } }?.let { (a, b) -> maxOf(a, b) / minOf(a, b) }
    val scored = catalog.handhelds.filter { it.id !in skip }.map { h ->
        val hw = foldForSearch(listOfNotNull(h.name, h.model, h.company).joinToString(" ")).split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
        var score = 0
        score += (words intersect hw).count { w -> w.any(Char::isDigit) } * 3 // model numbers ("5", "rp5", "thor") weigh most
        score += (words intersect hw).count { w -> w.none(Char::isDigit) } * 2
        if (chip != null && h.chipsets.any { c -> c.name?.let(::foldForSearch) == chip }) score += 3
        if (profile.ram != null && profile.ram in h.ram) score += 1
        // Same screen shape (4:3, 16:9, 3:2...).
        ratioOf(h.aspectRatio)?.let { r -> if (screenRatio > 0f && kotlin.math.abs(r - screenRatio) / r < 0.04f) score += 2 }
        // Same way round: a horizontal handheld's screen is wider than tall, a vertical one's taller than wide.
        when (h.formFactor) {
            "Horizontal" -> if (landscapePanel) score += 2
            "Vertical" -> if (!landscapePanel) score += 2
        }
        h to score
    }.sortedByDescending { it.second }
    val best = scored.firstOrNull() ?: return null
    val second = scored.getOrNull(1)?.second ?: 0
    // Needs enough evidence (a name match, or the chip, RAM, screen shape and orientation all agreeing) and a clear
    // lead over the next one. It's only a suggestion: the player confirms it.
    return best.first.takeIf { best.second >= 5 && best.second - second >= 2 }
}
