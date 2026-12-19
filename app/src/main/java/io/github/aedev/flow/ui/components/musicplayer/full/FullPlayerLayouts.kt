package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

/** Upright tablets keep the phone column, centred at this width. */
private val PortraitLargeMaxWidth = 600.dp

private val SmallestArtwork = 160.dp

@Immutable
internal class FullPlayerMeasures(
    val bottomInset: Dp,
    val artworkSize: Dp,
)

/** The cover's side in a window of [maxWidth] x [maxHeight]: what the title, the controls and the bars leave it. */
@Composable
internal fun fullPlayerMeasures(
    maxWidth: Dp,
    maxHeight: Dp,
    layout: MusicPlayerLayout,
    lyricLineRoom: Boolean,
): FullPlayerMeasures {
    // A camera cutout counts as well as the bars: on a flip phone's cover screen it can sit where the buttons go (#2749).
    val bottomInset =
        WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .asPaddingValues()
            .calculateBottomPadding()
    val topInset =
        WindowInsets.statusBars
            .union(WindowInsets.displayCutout)
            .asPaddingValues()
            .calculateTopPadding()
    val reservedHeight =
        topInset + 56.dp + 32.dp + 32.dp + 20.dp + 72.dp + 64.dp + lyricLineSpace(lyricLineRoom) + bottomInset
    val columnWidth = if (layout == MusicPlayerLayout.PORTRAIT_LARGE) min(maxWidth, PortraitLargeMaxWidth) else maxWidth
    val artworkMaxWidth = columnWidth - (PlayerHorizontalPadding * 2)
    return FullPlayerMeasures(
        bottomInset = bottomInset,
        artworkSize = min(maxHeight - reservedHeight, artworkMaxWidth).coerceAtLeast(SmallestArtwork),
    )
}

/** The player's parts arranged for the window's [layout]. [contentModifier] goes on the part the queue is pulled up over. */
@Composable
internal fun FullPlayerLayouts(
    layout: MusicPlayerLayout,
    slots: NowPlayingSlots,
    panes: PlayerPanes,
    immersive: Boolean,
    measures: FullPlayerMeasures,
    queueFraction: () -> Float,
    lyrics: (@Composable (Modifier) -> Unit)?,
    lyricLine: (@Composable (Modifier) -> Unit)?,
    controlsFolded: Boolean,
    contentModifier: Modifier,
    modifier: Modifier = Modifier,
    sidePane: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.fillMaxSize().then(modifier)) {
        when (layout) {
            MusicPlayerLayout.COMPACT -> {
                CompactPlayerLayout(
                    slots = slots,
                    artworkSize = measures.artworkSize,
                    queueFraction = queueFraction,
                    bottomInset = measures.bottomInset,
                    modifier = contentModifier,
                    lyrics = lyrics,
                    lyricLine = lyricLine,
                    controlsFolded = controlsFolded,
                )
            }

            MusicPlayerLayout.PORTRAIT_LARGE -> {
                CompactPlayerLayout(
                    slots = slots,
                    artworkSize = measures.artworkSize,
                    queueFraction = queueFraction,
                    bottomInset = measures.bottomInset,
                    modifier = Modifier.align(Alignment.TopCenter).widthIn(max = PortraitLargeMaxWidth).then(contentModifier),
                    lyricLine = lyricLine,
                )
            }

            MusicPlayerLayout.SPLIT -> {
                SplitPlayerLayout(
                    slots = slots,
                    queueFraction = queueFraction,
                    modifier = contentModifier,
                    lyrics = lyrics,
                    lyricLine = lyricLine,
                    controlsFolded = controlsFolded,
                )
            }

            MusicPlayerLayout.WIDE -> {
                WidePlayerLayout(slots, panes, immersive = immersive, sidePane)
            }
        }
    }
}
