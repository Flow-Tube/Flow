package io.github.aedev.flow.data.music.artwork

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.aedev.flow.player.resolver.MediaSourceBuilder

/**
 * [loop]'s clips as a playlist, one clipped source each, to loop with [androidx.media3.common.Player.REPEAT_MODE_ALL].
 * Over DASH each clip loads only its own byte ranges; with no clips the stream loops whole.
 */
@OptIn(UnstableApi::class)
internal fun musicVideoClipSources(
    factory: DataSource.Factory,
    loop: MusicVideoLoop,
): List<MediaSource> {
    val uri = Uri.parse(loop.url)

    fun stream(): MediaSource =
        loop.dashManifest?.let { runCatching { MediaSourceBuilder.buildDashSource(factory, it, uri) }.getOrNull() }
            ?: ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(uri))
    if (loop.clips.isEmpty()) return listOf(stream())
    return loop.clips.map { clip ->
        ClippingMediaSource
            .Builder(stream())
            .setStartPositionMs(clip.startMs)
            .setEndPositionMs(clip.endMs)
            .build()
    }
}
