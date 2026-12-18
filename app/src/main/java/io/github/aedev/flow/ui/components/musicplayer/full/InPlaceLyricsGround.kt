package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.aedev.flow.data.local.LyricsBackgroundStyle
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsCover
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsCoverLayer
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsBackdrop
import io.github.aedev.flow.ui.components.musicplayer.lyrics.rememberLyricsCover

/** The background picked for the lyrics page, which Hide the art shows behind lyrics on the cover (#2439). */
@Immutable
internal class InPlaceLyricsGround(
    val style: LyricsBackgroundStyle,
    val cover: LyricsCover?,
    // The colour the lyrics are measured and blended against, as on the lyrics page.
    val backdrop: Color,
)

/** The cover is loaded only while [enabled]; a last one stays for the fade out. */
@Composable
internal fun rememberInPlaceLyricsGround(
    style: LyricsBackgroundStyle,
    artworkUrl: String,
    baseColor: Color,
    enabled: Boolean,
): InPlaceLyricsGround {
    val usesCover = style != LyricsBackgroundStyle.SOLID
    val cover = rememberLyricsCover(artworkUrl, enabled = enabled && usesCover)
    return remember(style, cover, baseColor) {
        InPlaceLyricsGround(style, cover, cover?.backdrop?.takeIf { usesCover } ?: lyricsBackdrop(baseColor))
    }
}

/** [running] lets a Moving background drift; it is false whenever the lyrics are closed, hidden, dragged or paused. */
@Composable
internal fun InPlaceLyricsGroundLayer(
    ground: InPlaceLyricsGround,
    running: Boolean,
) {
    Box(modifier = Modifier.fillMaxSize().background(ground.backdrop)) {
        if (ground.style != LyricsBackgroundStyle.SOLID) {
            LyricsCoverLayer(
                cover = ground.cover,
                moving = ground.style == LyricsBackgroundStyle.MOVING,
                running = running,
            )
        }
    }
}
