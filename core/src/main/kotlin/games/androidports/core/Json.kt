package games.androidports.core

import kotlinx.serialization.json.Json

/** Lenient on purpose: a newer catalog with extra fields must never break an older app. */
val CatalogJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
