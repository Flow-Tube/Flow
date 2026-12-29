package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler

/** The `UC…` id of the channel the signed-in viewer acts as; null when signed out or in a build without sign-in. */
val LocalOwnChannelId = compositionLocalOf<String?> { null }

/** Whether [channelId] is the viewer's own channel, so the page offers the creator's actions instead of Subscribe. */
@Composable
fun isOwnChannel(channelId: String?): Boolean = channelId != null && channelId == LocalOwnChannelId.current

/** YouTube Studio's pages for the viewer's own channel and videos; the Studio app opens them when it is installed. */
object StudioLinks {
    fun channelVideos(channelId: String): String = "https://studio.youtube.com/channel/$channelId/videos"

    fun editVideo(videoId: String): String = "https://studio.youtube.com/video/$videoId/edit"
}

/** Stands where Subscribe would on the viewer's own channel or video, opening [url] in YouTube Studio. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MediaStudioButton(
    label: String,
    url: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val uriHandler = LocalUriHandler.current
    FilledTonalButton(
        onClick = { uriHandler.openUri(url) },
        contentPadding = if (compact) ButtonDefaults.ExtraSmallContentPadding else ButtonDefaults.ContentPadding,
        modifier = modifier.heightIn(min = if (compact) ButtonDefaults.ExtraSmallContainerHeight else ButtonDefaults.MinHeight),
    ) {
        Text(text = label, maxLines = 1)
    }
}
