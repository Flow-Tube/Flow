package io.github.aedev.flow.data.repository

import android.util.Log
import io.github.aedev.flow.di.MetadataClient
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.YouTubeLink
import io.github.aedev.flow.utils.parseYouTubeLink
import io.github.aedev.flow.utils.watchVideosUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns the videos of a `watch_videos` link into the list YouTube makes of them. YouTube answers the
 * link with a redirect to the first video in a new `TLGG…` list, which the watch request then reads
 * like any other playlist.
 */
@Singleton
class WatchVideosLists
    @Inject
    constructor(
        @param:MetadataClient private val client: OkHttpClient,
    ) {
        private val noRedirects by lazy {
            client
                .newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        /** The list id, or null when YouTube gave none or could not be reached. */
        suspend fun listId(videoIds: List<String>): String? {
            val url = watchVideosUrl(videoIds) ?: return null
            return withContext(PerformanceDispatcher.networkIO) {
                try {
                    // The consent answer keeps a European request from landing on the consent page instead.
                    val request =
                        Request
                            .Builder()
                            .url(url)
                            .header("Cookie", "SOCS=CAE=")
                            .build()
                    noRedirects.newCall(request).execute().use { response ->
                        response.header("Location")?.let(::listIdOf)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Resolving a watch_videos link failed", e)
                    null
                }
            }
        }

        private companion object {
            const val TAG = "WatchVideosLists"
        }
    }

/** The list a redirect to `watch?v=…&list=…` names; the location may leave out the host. */
internal fun listIdOf(location: String): String? {
    val absolute = if (location.startsWith("/")) "https://www.youtube.com$location" else location
    return (parseYouTubeLink(absolute) as? YouTubeLink.Video)?.playlistId
}
