/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.ArtistRelease
import io.github.aedev.flow.ui.components.music.common.rememberMusicArtworkColors
import io.github.aedev.flow.ui.theme.Dimensions

private val CoverSize = 88.dp
private val DiscPeek = 36.dp
private val DiscInset = 6.dp
private val LabelIconSize = 16.dp
private const val GROOVE_ALPHA = 0.35f
private const val GROOVE_SHARE = 0.68f
private const val LABEL_SHARE = 0.26f
private const val SUBTITLE_ALPHA = 0.8f

/**
 * The artist's newest release as a card in that record's own colours: a disc slides out from behind
 * the cover once when the card first shows, and a round Play plays it without opening it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ArtistLatestRelease(
    release: ArtistRelease,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberMusicArtworkColors(release.release.thumbnailUrl)
    val shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = MaterialTheme.shapes.small.bottomStart)
    val slide = remember(release.playlistId) { Animatable(0f) }
    val slideSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(release.playlistId) { slide.animateTo(1f, slideSpec) }
    val peekPx = with(LocalDensity.current) { DiscPeek.toPx() }

    Surface(
        onClick = onOpen,
        shape = shape,
        color = colors.container,
        contentColor = colors.onContainer,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Dimensions.ContentPaddingHorizontal),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Box(modifier = Modifier.size(width = CoverSize + DiscPeek, height = CoverSize)) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(vertical = DiscInset)
                            .size(CoverSize - DiscInset * 2)
                            .graphicsLayer { translationX = slide.value * peekPx + DiscInset.toPx() }
                            .drawBehind {
                                val radius = size.minDimension / 2f
                                drawCircle(color = colors.onContainer, radius = radius)
                                drawCircle(
                                    color = colors.container.copy(alpha = GROOVE_ALPHA),
                                    radius = radius * GROOVE_SHARE,
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                                drawCircle(color = colors.accent, radius = radius * LABEL_SHARE)
                            },
                )
                AsyncImage(
                    model = release.release.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(CoverSize)
                            .clip(MaterialTheme.shapes.large),
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NewReleases,
                        contentDescription = null,
                        modifier = Modifier.size(LabelIconSize),
                    )
                    Text(
                        text = stringResource(R.string.artist_latest_release),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(
                    text = release.release.title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        stringResource(
                            if (release.isSingle) R.string.subtitle_single_template else R.string.artist_release_album_template,
                            release.year.toString(),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = SUBTITLE_ALPHA),
                )
            }

            FilledIconButton(
                onClick = onPlay,
                shapes = IconButtonDefaults.shapes(),
                colors =
                    IconButtonDefaults.filledIconButtonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.play),
                    modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                )
            }
        }
    }
}
