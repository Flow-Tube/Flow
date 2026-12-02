/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.header

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.theme.Dimensions

private val DownloadProgressSize: Dp = 28.dp

/**
 * Trailing affordance of a music section header. Each shelf offers at most one, plus an optional
 * secondary one drawn before it.
 */
sealed interface MusicSectionAction {
    val onClick: () -> Unit

    data class PlayAll(
        override val onClick: () -> Unit,
    ) : MusicSectionAction

    data class SeeAll(
        override val onClick: () -> Unit,
    ) : MusicSectionAction

    data class Navigate(
        override val onClick: () -> Unit,
    ) : MusicSectionAction

    data class Refresh(
        override val onClick: () -> Unit,
    ) : MusicSectionAction

    /** Downloads the shelf's songs. [progress] is null while no download runs. */
    data class Download(
        override val onClick: () -> Unit,
        val progress: Float? = null,
        val isDownloaded: Boolean = false,
    ) : MusicSectionAction
}

/**
 * The single header for every music shelf, page section and lane. Replaces the four competing
 * headers the music surface used to carry, which disagreed on type scale, padding and colour.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    action: MusicSectionAction? = null,
    secondaryAction: MusicSectionAction? = null,
) {
    val navigate = action as? MusicSectionAction.Navigate

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (navigate != null) Modifier.clickable(onClick = navigate.onClick) else Modifier,
                ).padding(
                    horizontal = Dimensions.ContentPaddingHorizontal,
                    vertical = Dimensions.ContentPaddingVertical,
                ),
    ) {
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.ItemSpacing),
            ) {
                leading?.invoke()
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (secondaryAction == null) {
                action?.let { SectionAction(it) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionAction(secondaryAction)
                    action?.let { SectionAction(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionAction(action: MusicSectionAction) {
    when (action) {
        is MusicSectionAction.PlayAll -> {
            PlayAllButton(onClick = action.onClick)
        }

        is MusicSectionAction.SeeAll -> {
            IconButton(
                onClick = action.onClick,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(R.string.action_view_all),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is MusicSectionAction.Refresh -> {
            IconButton(
                onClick = action.onClick,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is MusicSectionAction.Navigate -> {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.ui_navigate),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        is MusicSectionAction.Download -> {
            val progress = action.progress
            IconButton(
                onClick = action.onClick,
                enabled = progress == null,
                shapes = IconButtonDefaults.shapes(),
            ) {
                if (progress != null) {
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(DownloadProgressSize))
                } else {
                    Icon(
                        imageVector = if (action.isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        contentDescription = stringResource(if (action.isDownloaded) R.string.downloaded else R.string.download_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayAllButton(onClick: () -> Unit) {
    val height = ButtonDefaults.ExtraSmallContainerHeight
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
        modifier = Modifier.heightIn(min = height),
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(
            text = stringResource(R.string.action_play_all),
            style = ButtonDefaults.textStyleFor(height),
        )
    }
}
