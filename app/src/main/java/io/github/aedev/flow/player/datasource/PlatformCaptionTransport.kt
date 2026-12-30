package io.github.aedev.flow.player.datasource

import android.content.Context
import android.net.Uri
import android.net.http.HttpEngine
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresExtension
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpEngineDataSource
import io.github.aedev.flow.network.AppProxyManager
import java.util.concurrent.Executors

/**
 * Fetches YouTube captions over Android's own Cronet, which YouTube serves a translated caption to
 * where it refuses the same URL over OkHttp with 429 (#1369). The engine is built on the first
 * caption, on the loader's thread, and kept for the process.
 */
@RequiresExtension(extension = Build.VERSION_CODES.S, version = HTTP_ENGINE_EXTENSION)
@UnstableApi
internal class PlatformCaptionTransport(
    private val context: Context,
) : DataSource.Factory {
    private val sources by lazy {
        HttpEngineDataSource
            .Factory(HttpEngine.Builder(context).build(), Executors.newSingleThreadExecutor())
            .setUserAgent(YouTubeHttpDataSource.DEFAULT_USER_AGENT)
            .setDefaultRequestProperties(GoogleVideoRequestPolicy.captionHeaders())
    }

    fun handles(uri: Uri): Boolean =
        GoogleVideoRequestPolicy.captionsOverPlatformCronet(uri.path, proxied = AppProxyManager.currentProxy() != null)

    override fun createDataSource(): DataSource = sources.createDataSource()
}

private const val HTTP_ENGINE_EXTENSION = 7

/** Android 14 has the platform Cronet; 12 and 13 get it from a Google Play system update, and older versions never do. */
@ChecksSdkIntAtLeast(extension = Build.VERSION_CODES.S, api = HTTP_ENGINE_EXTENSION)
private fun hasPlatformCronet(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= HTTP_ENGINE_EXTENSION

@UnstableApi
internal fun platformCaptionTransportOrNull(context: Context): PlatformCaptionTransport? =
    if (hasPlatformCronet()) PlatformCaptionTransport(context) else null
