package games.androidports.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.decodeFromStream
import java.io.IOException
import java.security.MessageDigest

/** Network seam. The app implements this with OkHttp; tests use a fake. Throw IOException on failure. */
interface Fetcher {
    suspend fun get(url: String): ByteArray
}

/** Storage seam. The app implements this with filesDir; tests use a map. */
interface FileStore {
    fun read(name: String): ByteArray?
    /** Same bytes as [read], as a stream, so big files can be parsed without holding a copy and a string of them too. */
    fun openRead(name: String): java.io.InputStream? = read(name)?.inputStream()
    /** Must be atomic: readers see the old bytes or the new bytes, never a partial write. */
    fun writeAtomic(name: String, data: ByteArray)
}

class UnsupportedSchemaException(val found: Int) :
    IOException("Catalog schema v$found is newer than this app supports. Please update the app.")

class CatalogIntegrityException(file: String) : IOException("Downloaded $file did not match its published checksum.")

sealed interface SyncResult {
    val catalog: Catalog?
    data class UpToDate(override val catalog: Catalog) : SyncResult
    data class Updated(override val catalog: Catalog, val changedFiles: List<String>) : SyncResult
    /** Sync failed (offline, bad checksum, ...). [catalog] is whatever was cached, if anything. */
    data class Failed(val error: Throwable, override val catalog: Catalog?) : SyncResult
}

class CatalogRepository(
    private val baseUrl: String,
    private val fetcher: Fetcher,
    private val store: FileStore,
    private val json: kotlinx.serialization.json.Json = CatalogJson,
) {
    private val base = baseUrl.trimEnd('/')

    companion object {
        const val SUPPORTED_SCHEMA = 1
        const val MANIFEST = "manifest.json"
        private val REQUIRED = listOf("games", "handhelds", "collections", "platforms", "compat")
    }

    /** Cached catalog from disk, or null if nothing (valid) is cached yet. Never touches the network. */
    fun loadCached(): Catalog? = try {
        val manifest = store.read(MANIFEST)?.let { json.decodeFromString<Manifest>(it.decodeToString()) }
        manifest?.takeIf { it.schemaVersion == SUPPORTED_SCHEMA }?.let(::loadFiles)
    } catch (e: Exception) {
        null // corrupt cache: treat as empty; the next sync rewrites it
    }

    /**
     * Fetch the manifest; download only files whose sha256 changed; verify each; then publish the
     * new manifest last, so a crash mid-sync leaves the previous consistent cache intact.
     *
     * [known] is the catalog the caller already loaded from this cache (e.g. via [loadCached] at startup): passing it
     * saves parsing every file a second time when nothing changed.
     */
    suspend fun sync(known: Catalog? = null): SyncResult {
        val cachedBefore = known ?: loadCached()
        return try {
            val remoteBytes = fetcher.get("$base/v$SUPPORTED_SCHEMA/$MANIFEST")
            val remote = json.decodeFromString<Manifest>(remoteBytes.decodeToString())
            if (remote.schemaVersion > SUPPORTED_SCHEMA) throw UnsupportedSchemaException(remote.schemaVersion)

            val local = store.read(MANIFEST)
                ?.let { runCatching { json.decodeFromString<Manifest>(it.decodeToString()) }.getOrNull() }
            if (cachedBefore != null && local?.version == remote.version) return SyncResult.UpToDate(cachedBefore)

            val changed = mutableListOf<String>()
            for (name in REQUIRED) {
                val entry = remote.files[name] ?: throw IOException("Manifest is missing '$name'")
                val fileName = "$name.json"
                val cachedOk = local?.files?.get(name)?.sha256 == entry.sha256 &&
                    store.read(fileName)?.let { sha256(it) == entry.sha256 } == true
                if (cachedOk) continue
                val bytes = fetcher.get("$base/${entry.path}")
                if (sha256(bytes) != entry.sha256) throw CatalogIntegrityException(name)
                store.writeAtomic(fileName, bytes)
                changed += name
            }
            store.writeAtomic(MANIFEST, remoteBytes)
            SyncResult.Updated(loadFiles(remote), changed)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            SyncResult.Failed(e, cachedBefore)
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun loadFiles(m: Manifest): Catalog {
        fun <T> read(name: String, ser: kotlinx.serialization.KSerializer<T>): List<T> {
            val stream = store.openRead("$name.json") ?: throw IOException("missing cached $name.json")
            return stream.use { json.decodeFromStream(FileOf.serializer(ser), it).items }
        }
        return Catalog(
            version = m.version,
            imageBase = m.imageBase,
            games = read("games", Game.serializer()),
            handhelds = read("handhelds", Handheld.serializer()),
            collections = read("collections", GameCollection.serializer()),
            platforms = read("platforms", Platform.serializer()),
            reports = read("compat", Report.serializer()),
        )
    }
}

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
