package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

private val SplitHorizontalPadding = 24.dp
private val SplitVerticalPadding = 12.dp
private val SplitGap = 32.dp
private val SplitRowGap = 10.dp

// Every button style's transport fits here, so the column holds title to actions without scrolling.
private val SplitTransportMaxHeight = 56.dp
private const val ART_WIDTH_FRACTION = 0.42f

// Three columns share the width beside lyrics, so the cover keeps less than a third of it.
private const val BESIDE_ART_WIDTH_FRACTION = 0.3f

/**
 * Short landscape windows: the cover on the start side at the height the window allows, and the
 * details and controls beside it, centred and scrolling only when a very short window needs it.
 * With [lyricsBeside] the lyrics take a column of their own at the end, as the tablet layout's side
 * pane does, and the cover gives up some width for them.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SplitPlayerLayout(
    slots: NowPlayingSlots,
    queueFraction: () -> Float,
    modifier: Modifier = Modifier,
    // Lyrics shown in place take the cover's space, so the cover and its skip swipes leave.
    lyrics: (@Composable (Modifier) -> Unit)? = null,
    lyricLine: (@Composable (Modifier) -> Unit)? = null,
    controlsFolded: Boolean = false,
    lyricsBeside: Boolean = false,
) {
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - queueFraction() / 0.4f).coerceIn(0f, 1f) }
                .then(modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = SplitHorizontalPadding, vertical = SplitVerticalPadding),
    ) {
        val besideShown = lyrics != null && lyricsBeside
        val artworkSize by animateDpAsState(
            targetValue = min(maxHeight, maxWidth * if (besideShown) BESIDE_ART_WIDTH_FRACTION else ART_WIDTH_FRACTION),
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "splitArtworkSize",
        )
        val columnHeight = maxHeight
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(SplitGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lyrics != null && !lyricsBeside) {
                lyrics(Modifier.size(artworkSize))
            } else {
                slots.artwork(
                    Modifier
                        .size(artworkSize)
                        .graphicsLayer {
                            val scale = 1f - queueFraction() * 0.10f
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = columnHeight),
                verticalArrangement = Arrangement.spacedBy(SplitRowGap, Alignment.CenterVertically),
            ) {
                slots.topBar(Modifier)
                slots.header(Modifier)
                lyricLine?.invoke(Modifier)
                slots.progress(Modifier)
                FoldedUnderLyrics(folded = controlsFolded, verticalArrangement = Arrangement.spacedBy(SplitRowGap)) {
                    slots.controls(Modifier.heightIn(max = SplitTransportMaxHeight))
                    slots.actions(Modifier)
                }
            }
            if (besideShown) lyrics?.invoke(Modifier.weight(1f).fillMaxHeight())
        }
    }
}
