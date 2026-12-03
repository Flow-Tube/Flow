package io.github.aedev.flow.player.preload

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Media3 preloads only when another item follows the current one. Under repeat one, or repeat all
 * with a single item, the item after the current one is itself, and Media3 1.11 can then hold that
 * period twice in its queue and crash building analytics (androidx/media#2987, #2591).
 */
@OptIn(UnstableApi::class)
internal object PreloadPolicy {
    fun configuration(
        repeatMode: @Player.RepeatMode Int,
        mediaItemCount: Int,
        wanted: ExoPlayer.PreloadConfiguration,
    ): ExoPlayer.PreloadConfiguration =
        if (repeatMode == Player.REPEAT_MODE_ONE || mediaItemCount < 2) ExoPlayer.PreloadConfiguration.DEFAULT else wanted
}
