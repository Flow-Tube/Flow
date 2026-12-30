package io.github.aedev.flow.player.datasource

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CaptionTextFetcher"

/**
 * Reads a whole caption file as text, over the transport the player uses for captions: YouTube refuses
 * a translated one over OkHttp (#1369). OkHttp takes over where that transport is missing or fails.
 */
@Singleton
class CaptionTextFetcher internal constructor(
    private val overPlatform: ((String) -> String?)?,
    private val httpClient: OkHttpClient,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        httpClient: OkHttpClient,
    ) : this(platformFetch(context), httpClient)

    /** The text at [url], or null when no transport could load it. Blocks. */
    fun fetch(url: String): String? = overPlatform?.attempt(url) ?: ::overOkHttp.attempt(url)

    private fun overOkHttp(url: String): String? =
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }

    private fun ((String) -> String?).attempt(url: String): String? =
        try {
            invoke(url)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "Caption fetch failed: ${e.message}")
            null
        }
}

@OptIn(UnstableApi::class)
private fun platformFetch(context: Context): ((String) -> String?)? {
    val transport = platformCaptionTransportOrNull(context) ?: return null
    return { url ->
        val uri = Uri.parse(url)
        if (transport.handles(uri)) {
            DataSourceInputStream(transport.createDataSource(), DataSpec(uri)).use { it.readBytes().decodeToString() }
        } else {
            null
        }
    }
}
