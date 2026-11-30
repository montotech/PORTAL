package games.androidports.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Sends compatibility reports and port suggestions to the catalog Worker, which writes them to Softr. */
class SubmissionClient(
    private val baseUrl: String,
    private val client: OkHttpClient = Http.with(15, 30),
) {
    private suspend fun post(path: String, body: JsonObject): Result<Unit> = postForBody(path, body).map { }

    /** Posts and returns the Worker's JSON answer. */
    private suspend fun postForBody(path: String, body: JsonObject): Result<JsonObject?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + path)
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val answer = client.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    // The Worker answers { ok:false, error:"..." } with wording meant for people.
                    val msg = runCatching {
                        Json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
                    }.getOrNull()
                    throw IOException(msg ?: "Couldn't send that right now. Try again in a bit.")
                }
                runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            }
            Result.success(answer)
        } catch (e: IOException) {
            Result.failure(IOException(e.message?.takeIf { !it.startsWith("Unable to resolve") && !it.contains("timeout", true) }
                ?: "Couldn't reach Portal's server. Check your connection and try again."))
        }
    }

    suspend fun sendReport(
        gameId: String,
        gameName: String,
        rating: String,
        deviceId: String?,
        deviceName: String,
        processorId: String?,
        customProcessor: String,
        ram: String?,
        notes: String,
        portVersion: String = "",
    ): Result<Unit> = post("/v1/report", buildJsonObject {
        put("gameId", gameId)
        put("gameName", gameName)
        put("rating", rating)
        put("deviceName", deviceName)
        if (deviceId != null) put("deviceId", deviceId) else put("customDevice", deviceName)
        if (processorId != null) put("processorId", processorId) else if (customProcessor.isNotBlank()) put("customProcessor", customProcessor)
        if (!ram.isNullOrBlank()) put("ram", ram)
        if (notes.isNotBlank()) put("notes", notes)
        if (portVersion.isNotBlank()) put("portVersion", portVersion)
    })

    /** A star rating, 0.5 to 5 in half stars. Answers the new rating's record id. */
    suspend fun sendRating(gameId: String, rating: Double): Result<String?> =
        postForBody("/v1/rate", buildJsonObject {
            put("gameId", gameId)
            put("rating", rating)
        }).map { runCatching { it?.get("id")?.jsonPrimitive?.content }.getOrNull()?.takeIf { id -> id != "null" } }

    /** Changes this device's earlier rating ([id] from [sendRating]). */
    suspend fun updateRating(gameId: String, id: String, rating: Double): Result<Unit> =
        post("/v1/rate", buildJsonObject {
            put("gameId", gameId)
            put("id", id)
            put("rating", rating)
        })

    /** Removes this device's rating. */
    suspend fun removeRating(gameId: String, id: String): Result<Unit> =
        post("/v1/unrate", buildJsonObject {
            put("gameId", gameId)
            put("id", id)
        })

    /** Anonymous Statistics: the port for [gameId], installed from its release, is the Android app [packageName]. */
    suspend fun sendPackage(gameId: String, packageName: String, releaseFile: String, releaseVersion: String): Result<Unit> =
        post("/v1/package", buildJsonObject {
            put("gameId", gameId)
            put("packageName", packageName)
            if (releaseFile.isNotBlank()) put("releaseFile", releaseFile)
            if (releaseVersion.isNotBlank()) put("releaseVersion", releaseVersion)
        })

    suspend fun sendSuggestion(gameName: String, sourceUrl: String, testedDevice: String, notes: String): Result<Unit> =
        post("/v1/submit", buildJsonObject {
            put("gameName", gameName)
            put("sourceUrl", sourceUrl)
            put("swear", true)
            if (testedDevice.isNotBlank()) put("testedDevice", testedDevice)
            if (notes.isNotBlank()) put("notes", notes)
        })
}
