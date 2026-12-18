package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.R

private val ThumbnailSize = 48.dp
private val ThumbnailGap = 12.dp

/**
 * The cover, small, beside the title while lyrics hold its place (#2439). It grows in as
 * the cover leaves and shrinks away as it comes back; a tap closes the lyrics and brings the cover back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsCoverThumbnail(
    visible: Boolean,
    thumbnailUrl: String?,
    onClick: () -> Unit,
) {
    // Effects specs, not spatial ones: a spatial spring overshoots, and a size below zero would crash.
    val sizeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<IntSize>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedVisibility(
        visible = visible && thumbnailUrl != null,
        enter = expandHorizontally(sizeSpec, expandFrom = Alignment.Start) + fadeIn(fadeSpec),
        exit = shrinkHorizontally(sizeSpec, shrinkTowards = Alignment.Start) + fadeOut(fadeSpec),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = stringResource(R.string.album_art),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(ThumbnailSize)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(
                            onClickLabel = stringResource(R.string.music_lyrics_show_cover),
                            role = Role.Button,
                            onClick = onClick,
                        ),
            )
            Spacer(modifier = Modifier.width(ThumbnailGap))
        }
    }
}
