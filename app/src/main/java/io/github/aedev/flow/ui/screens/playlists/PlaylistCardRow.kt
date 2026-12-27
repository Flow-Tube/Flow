package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.ui.components.shared.ArtworkThumbnail
import io.github.aedev.flow.ui.components.shared.MediaArtworkTint
import io.github.aedev.flow.ui.components.shared.MediaThumbnail
import io.github.aedev.flow.ui.components.shared.artworkTintOf
import io.github.aedev.flow.ui.components.shared.onMenuKey
import io.github.aedev.flow.ui.components.shared.rememberArtworkAccent
import io.github.aedev.flow.utils.ThumbnailUrlResolver

private val CardCoverSize = 72.dp
private val CardPadding = 12.dp
private val CardGap = 12.dp
private const val SQUARE = 1f

/** How colourful a Soft card may get (CIELAB a*b* distance): enough to read as the cover's hue, well short of it. */
internal const val SOFT_CARD_MAX_CHROMA = 10.0

/** The card's tint for [colour] from the cover's [accent]; null keeps the theme's own surface. */
internal fun playlistCardTint(
    accent: Color?,
    colour: PlaylistCardColour,
    scheme: ColorScheme,
): MediaArtworkTint? =
    when {
        accent == null || colour == PlaylistCardColour.THEME -> null
        colour == PlaylistCardColour.SOFT -> artworkTintOf(accent, scheme, maxChroma = SOFT_CARD_MAX_CHROMA)
        else -> artworkTintOf(accent, scheme)
    }

/**
 * One playlist as a card, the optional look of the compact layout (#2769). Once the cover has
 * loaded, the card takes its colour as [colour] asks; until then, with no cover, and under
 * [PlaylistCardColour.THEME], it keeps the theme's surface and the cover's colour is never read.
 * [trailing] gets the ink of the card, or null on the theme's surface.
 */
@Composable
internal fun PlaylistCardRow(
    playlist: PlaylistInfo,
    isMusic: Boolean,
    onClick: () -> Unit,
    onPlay: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    colour: PlaylistCardColour = PlaylistCardColour.ARTWORK,
    trailing: @Composable RowScope.(tint: Color?) -> Unit,
) {
    val thumbnailUrl = playlist.thumbnailUrl.ifBlank { null }
    var loadedCover by remember(thumbnailUrl) { mutableStateOf<String?>(null) }
    val accent = rememberArtworkAccent(loadedCover.takeIf { colour != PlaylistCardColour.THEME })
    val scheme = MaterialTheme.colorScheme
    val tint = remember(accent, colour, scheme) { playlistCardTint(accent, colour, scheme) }
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .then(if (onLongClick != null) Modifier.onMenuKey(onLongClick) else Modifier)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button),
        shape = MaterialTheme.shapes.extraLarge,
        color = tint?.container ?: scheme.surfaceContainer,
        contentColor = tint?.onContainer ?: scheme.onSurface,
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
                    onLoaded = { loadedCover = artworkUrl },
                )
            } else {
                MediaThumbnail(
                    videoId = "",
                    thumbnailUrl = thumbnailUrl,
                    width = CardCoverSize,
                    shape = MaterialTheme.shapes.large,
                    aspectRatio = SQUARE,
                    placeholder = Icons.AutoMirrored.Outlined.PlaylistPlay,
                    // The drawn file's own cache key: a YouTube thumbnail is fetched at a size-picked URL.
                    onImageCached = { key -> loadedCover = key },
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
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
                    color = tint?.onContainer ?: scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onPlay != null && playlist.videoCount > 0) {
                FilledTonalIconButton(
                    onClick = onPlay,
                    colors =
                        if (tint != null) {
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = tint.raised,
                                contentColor = tint.onContainer,
                            )
                        } else {
                            IconButtonDefaults.filledTonalIconButtonColors()
                        },
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.play))
                }
            }
            trailing(tint?.onContainer)
        }
    }
}
