package games.androidports.app

import android.content.Context
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options

/**
 * Loads an installed app's icon for "appicon:<package>": the picture of a game the user added to their Play tab from
 * their own apps (they have no cover in the catalog).
 */
class AppIconFetcher(private val context: Context, private val pkg: String) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val icon = context.packageManager.getApplicationIcon(pkg)
        return DrawableResult(drawable = icon, isSampled = false, dataSource = DataSource.DISK)
    }

    // (Coil turns the "appicon:<package>" text into a Uri before choosing how to fetch it.)
    class Factory(private val context: Context) : Fetcher.Factory<android.net.Uri> {
        override fun create(data: android.net.Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == "appicon") data.schemeSpecificPart?.takeIf { it.isNotBlank() }?.let { AppIconFetcher(context.applicationContext, it) } else null
    }
}
