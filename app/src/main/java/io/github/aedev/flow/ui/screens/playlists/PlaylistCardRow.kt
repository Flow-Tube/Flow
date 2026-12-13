package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.ui.components.shared.ArtworkThumbnail
import io.github.aedev.flow.ui.components.shared.MediaThumbnail
import io.github.aedev.flow.ui.components.shared.MediaThumbnailDefaults
import io.github.aedev.flow.utils.ThumbnailUrlResolver

private val CardCoverSize = 72.dp
private val CardVideoCoverWidth = CardCoverSize * MediaThumbnailDefaults.VideoAspectRatio
private val CardPadding = 12.dp
private val CardGap = 14.dp

/** One playlist as a card, the optional look of the compact layout (#2769). */
@Composable
internal fun PlaylistCardRow(
    playlist: PlaylistInfo,
    isMusic: Boolean,
    onClick: () -> Unit,
    onPlay: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit,
) {
    val thumbnailUrl = playlist.thumbnailUrl.ifBlank { null }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            if (isMusic) {
                val sizePx = with(LocalDensity.current) { CardCoverSize.roundToPx() }
                val artworkUrl =
                    remember(thumbnailUrl, sizePx) {
                        thumbnailUrl?.let { ThumbnailUrlResolver.resolveMusicThumbnail(videoId = "", rawUrl = it, size = sizePx) }
                    }
                ArtworkThumbnail(
                    thumbnailUrl = artworkUrl,
                    size = CardCoverSize,
                    shape = MaterialTheme.shapes.large,
                    placeholder = Icons.Rounded.MusicNote,
                )
            } else {
                MediaThumbnail(
                    videoId = "",
                    thumbnailUrl = thumbnailUrl,
                    width = CardVideoCoverWidth,
                    shape = MaterialTheme.shapes.large,
                    placeholder = Icons.AutoMirrored.Outlined.PlaylistPlay,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        if (isMusic) {
                            stringResource(R.string.tracks_count_template, playlist.videoCount)
                        } else {
                            pluralStringResource(R.plurals.videos_count_template, playlist.videoCount, playlist.videoCount)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onPlay != null && playlist.videoCount > 0) {
                FilledTonalIconButton(onClick = onPlay) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.play))
                }
            }
            trailing()
        }
    }
}
