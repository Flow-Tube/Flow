/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.card

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.innertube.models.AlbumItem
import io.github.aedev.flow.innertube.models.ArtistItem
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.ui.components.music.common.rememberMusicArtworkColors
import io.github.aedev.flow.ui.components.shared.ExplicitBadge
import io.github.aedev.flow.ui.components.shared.flowArtistShape
import io.github.aedev.flow.ui.components.shared.onMenuKey
import io.github.aedev.flow.utils.formatDuration

private val TopResultArtworkSize = 104.dp
private const val SUBTITLE_ALPHA = 0.8f

/**
 * The first search hit, given a card of its own in the colours of its artwork, with two actions as
 * a button group whose pressed member widens: Play and Radio for a song or video, Shuffle and
 * Radio for an artist, Play and Shuffle for an album or playlist.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TopResultCard(
    item: YTItem,
    onClick: () -> Unit,
    onPrimaryActionClick: () -> Unit,
    onSecondaryActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
) {
    val colors = rememberMusicArtworkColors(item.thumbnail)
    val (primaryAction, secondaryAction) = item.topResultActions()

    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .then(if (onLongClick != null) Modifier.onMenuKey(onLongClick) else Modifier)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        shape = MaterialTheme.shapes.largeIncreased,
        colors =
            CardDefaults.cardColors(
                containerColor = colors.container,
                contentColor = colors.onContainer,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = item.thumbnail,
                    contentDescription = null,
                    modifier =
                        Modifier
                            .size(TopResultArtworkSize)
                            .clip(if (item is ArtistItem) flowArtistShape() else MaterialTheme.shapes.large),
                    contentScale = ContentScale.Crop,
                )
                Spacer(modifier = Modifier.width(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = colors.onContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleColor = colors.onContainer.copy(alpha = SUBTITLE_ALPHA)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item is SongItem && item.explicit) {
                            ExplicitBadge(tint = subtitleColor)
                        }
                        Text(
                            text = item.topResultSubtitle(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onMenuClick != null) {
                    IconButton(onClick = onMenuClick) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more_options),
                            tint = colors.onContainer,
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.onContainer,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            ButtonGroup(
                overflowIndicator = {},
                modifier = Modifier.fillMaxWidth(),
            ) {
                customItem({
                    TopResultButton(
                        action = primaryAction,
                        onClick = onPrimaryActionClick,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    )
                }) {}
                customItem({
                    TopResultButton(
                        action = secondaryAction,
                        onClick = onSecondaryActionClick,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.tonalContainer, contentColor = colors.onContainer),
                    )
                }) {}
            }
        }
    }
}

private enum class TopResultAction(
    val icon: ImageVector,
    @param:StringRes val label: Int,
) {
    Play(Icons.Rounded.PlayArrow, R.string.play),
    Shuffle(Icons.Rounded.Shuffle, R.string.shuffle),
    Radio(Icons.Rounded.Radio, R.string.radio),
}

private fun YTItem.topResultActions(): Pair<TopResultAction, TopResultAction> =
    when (this) {
        is SongItem -> TopResultAction.Play to TopResultAction.Radio
        is ArtistItem -> TopResultAction.Shuffle to TopResultAction.Radio
        is AlbumItem, is PlaylistItem -> TopResultAction.Play to TopResultAction.Shuffle
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ButtonGroupScope.TopResultButton(
    action: TopResultAction,
    onClick: () -> Unit,
    colors: ButtonColors,
) {
    val buttonHeight = ButtonDefaults.MinHeight
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(buttonHeight),
        colors = colors,
        interactionSource = interaction,
        contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight, hasStartIcon = true),
        modifier =
            Modifier
                .weight(1f)
                .heightIn(min = buttonHeight)
                .animateWidth(interaction),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.iconSizeFor(buttonHeight)),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(buttonHeight)))
        Text(
            text = stringResource(action.label),
            style = ButtonDefaults.textStyleFor(buttonHeight),
        )
    }
}

@Composable
private fun YTItem.topResultSubtitle(): String =
    when (this) {
        is ArtistItem -> {
            val kind = stringResource(R.string.subtitle_artist)
            subscriberCountText?.let { stringResource(R.string.subtitle_with_detail_template, kind, it) } ?: kind
        }

        is SongItem -> {
            val names = artists.joinToString { it.name }
            val kind =
                if (isVideoSong) {
                    stringResource(R.string.subtitle_video_prefix, names)
                } else {
                    stringResource(R.string.subtitle_song_prefix, names)
                }
            listOfNotNull(viewCountText, duration?.takeIf { it > 0 }?.let { formatDuration(it) }).fold(kind) { line, detail ->
                stringResource(R.string.subtitle_with_detail_template, line, detail)
            }
        }

        is AlbumItem -> {
            val names = artists?.joinToString { it.name }.orEmpty()
            releaseType?.let { stringResource(R.string.subtitle_with_detail_template, it, names) }
                ?: stringResource(R.string.subtitle_album_template, names)
        }

        is PlaylistItem -> {
            stringResource(R.string.subtitle_playlist_template, author?.name ?: "")
        }
    }
