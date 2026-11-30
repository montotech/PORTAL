package games.androidports.app

import games.androidports.core.Fetcher
import games.androidports.core.FileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * One HTTP client for the whole app. Each part derives its own timeouts from it with newBuilder(), which shares the
 * connection pool and threads instead of starting a separate set for every feature.
 */
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun with(connectS: Long, readS: Long): OkHttpClient =
        client.newBuilder().connectTimeout(connectS, TimeUnit.SECONDS).readTimeout(readS, TimeUnit.SECONDS).build()
}

class OkHttpFetcher(
    private val client: OkHttpClient = Http.client,
) : Fetcher {
    override suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code} for $url")
            res.body?.bytes() ?: throw IOException("Empty response for $url")
        }
    }
}

/** Catalog cache in app-private storage. Writes go to a temp file, then rename, so they are atomic. */
class FilesFileStore(private val dir: File) : FileStore {
    init { dir.mkdirs() }

    override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.isFile }?.readBytes()

    override fun openRead(name: String): java.io.InputStream? =
        File(dir, name).takeIf { it.isFile }?.inputStream()?.buffered(64 * 1024)

    override fun writeAtomic(name: String, data: ByteArray) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(File(dir, name))) {
            tmp.delete()
            throw IOException("Could not save $name")
        }
    }
}
