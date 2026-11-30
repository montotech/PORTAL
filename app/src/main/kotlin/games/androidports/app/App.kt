package games.androidports.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import games.androidports.core.CatalogRepository

class App : Application(), ImageLoaderFactory {
    val repository: CatalogRepository by lazy {
        CatalogRepository(BuildConfig.CATALOG_URL, OkHttpFetcher(), FilesFileStore(filesDir.resolve("catalog")))
    }
    val submissions: SubmissionClient by lazy { SubmissionClient(BuildConfig.API_URL) }
    val favorites: FavoritesStore by lazy { FavoritesStore(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }

    override fun onCreate() {
        super.onCreate()
        // Crash, freeze and event log (Settings › Debug › Share Logs). Hooks go in now; its file work runs off the main thread.
        AppLog.init(this)
        // Anonymous Statistics: on unless turned off in Settings or the setup wizard.
        Stats.load(this)
        // Potato Mode from the first frame (settings haven't loaded yet): the last answer, or the hardware check once.
        Potato.on = Potato.startValue(this)
        // Background check for newer versions of installed ports, every 12 hours. (WorkManager's setup is slow, so it
        // doesn't run on the main thread.)
        Thread({ runCatching { PortUpdates.schedule(this) } }, "portal-init").start()
        // Release-check answers kept between runs (Releases.kt), so unchanged repos cost no GitHub rate limit.
        ReleaseFetcher.diskDir = cacheDir.resolve("releases")
    }

    /**
     * One shared image loader for the whole app.
     * - Images are decoded at the size they're shown (Coil reads it from the layout), never at full resolution.
     * - Covers and screenshots have no transparency, so they decode as RGB_565: half the memory of full colour.
     *   Device photos with a transparent background keep full colour automatically.
     * - The memory cache is capped at 25% of the app's memory; anything scrolled out of view can be dropped from it,
     *   and Android's low-memory signals clear it.
     * - Catalog image names change whenever the image does, so the disk cache keeps them without re-checking the server.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        // Potato Mode (as last known: settings load after this): a smaller memory cache and no cross-fades.
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(if (Potato.lastKnown(this)) 0.15 else 0.25).build() }
        // The app's one shared HTTP client (Infra.kt), so images reuse its connections instead of opening a second pool.
        .callFactory(Http.client)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(300L * 1024 * 1024).build() }
        .allowRgb565(true)
        // Potato Mode: two pictures decoded at a time, not one per core: on a 2 GB, 4-core phone decoding many at once
        // fights for memory and makes the picture you're waiting for slower too.
        .apply { if (Potato.lastKnown(this@App)) decoderDispatcher(potatoDecoders) }
        .respectCacheHeaders(false)
        // Games added from the user's own apps show their app icon ("appicon:<package>").
        .components { add(AppIconFetcher.Factory(this@App)) }
        .crossfade(if (Potato.lastKnown(this)) 0 else 120)
        .build()
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val potatoDecoders = kotlinx.coroutines.Dispatchers.Default.limitedParallelism(2)
