package io.github.aedev.flow.ui.components.music.item

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.WatchProgressBar
import io.github.aedev.flow.ui.components.shared.card.isWatchedProgress
import io.github.aedev.flow.ui.components.shared.card.rememberWatchProgress
import io.github.aedev.flow.ui.theme.ArtworkScrimContent
import io.github.aedev.flow.ui.theme.artworkScrim

private const val PLAYED_SCRIM_ALPHA = 0.6f
private val PlayedIconSize = 16.dp
private val PlayedIconPadding = 4.dp

/** How far a podcast episode was heard, over its artwork: a line, and a check once it counts as played. */
@Composable
internal fun BoxScope.EpisodeProgress(videoId: String) {
    val progress = rememberWatchProgress(videoId) ?: return
    if (isWatchedProgress(progress)) {
        Surface(
            modifier = Modifier.align(Alignment.Center),
            shape = CircleShape,
            color = artworkScrim(PLAYED_SCRIM_ALPHA),
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.podcast_played),
                tint = ArtworkScrimContent,
                modifier = Modifier.padding(PlayedIconPadding).size(PlayedIconSize),
            )
        }
    }
    WatchProgressBar(progress = progress, modifier = Modifier.align(Alignment.BottomStart))
}
