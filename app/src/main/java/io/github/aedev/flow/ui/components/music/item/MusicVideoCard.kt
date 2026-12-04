/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.item

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.ui.components.shared.DurationBadge
import io.github.aedev.flow.ui.components.shared.MediaThumbnailDefaults

private val VideoCardHeight = 124.dp

/**
 * A music video as a 16:9 card. In a lane it keeps a fixed thumbnail height; with [fillMaxWidth]
 * it takes its grid cell's width. The duration badge shows only when [durationSeconds] is known.
 */
@Composable
internal fun MusicVideoCard(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    mediaId: String? = null,
    durationSeconds: Int? = null,
    fillMaxWidth: Boolean = false,
    isDownloaded: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    MusicCollectionCard(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        thumbnailHeight = VideoCardHeight,
        aspectRatio = MediaThumbnailDefaults.VideoAspectRatio,
        fillMaxWidth = fillMaxWidth,
        mediaId = mediaId,
        isDownloaded = isDownloaded,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        trailingContent =
            durationSeconds?.takeIf { it > 0 }?.let { seconds ->
                {
                    DurationBadge(
                        seconds = seconds,
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(MediaThumbnailDefaults.BadgePadding),
                    )
                }
            },
    )
}
