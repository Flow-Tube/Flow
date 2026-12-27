package io.github.aedev.flow.ui.components.library

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.shared.MediaIconBadge
import io.github.aedev.flow.ui.components.shared.card.VideoCardSheets
import io.github.aedev.flow.ui.components.shared.card.VideoCardThumbnail
import io.github.aedev.flow.ui.components.shared.card.rememberVideoCardState
import io.github.aedev.flow.ui.components.shared.feedStripCardWidth
import io.github.aedev.flow.ui.components.shared.focusLift
import io.github.aedev.flow.ui.components.shared.onMenuKey

internal val LibraryShelfCardWidth = 220.dp
internal val LibraryShelfArtworkHeight = LibraryShelfCardWidth * 9f / 16f

/** A shelf card's width: the phone's pinned width, derived from the shelf's own width once it widens. */
internal fun libraryShelfCardWidth(
    availableWidth: Dp,
    small: Boolean = false,
): Dp = feedStripCardWidth(availableWidth, if (small) SmallLibraryShelfCardWidth else LibraryShelfCardWidth)

private val SmallLibraryShelfCardWidth = 148.dp

/** How a shelf's video menu takes a video off that shelf: the label and action of its list page's own menu. */
@Immutable
internal class LibraryShelfRemoval(
    val label: String,
    val remove: (Video) -> Unit,
)

/**
 * A video on a Library shelf, drawn as every other video card: watch progress, DeArrow and badges on the
 * thumbnail, and on long press the menu its list page opens, ending in [removal]. Device files have no menu.
 */
@Composable
internal fun LibraryShelfVideoCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = LibraryShelfCardWidth,
    removal: LibraryShelfRemoval? = null,
) {
    val state = rememberVideoCardState(video)
    val hasMenu = !LocalMediaIds.isLocal(video.id)
    val openMenu = { state.sheets.showQuickActions = true }
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .width(width)
                .focusLift(interactionSource)
                .then(if (hasMenu) Modifier.onMenuKey(openMenu) else Modifier)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onLongClickLabel = if (hasMenu) stringResource(R.string.more_options) else null,
                    onLongClick = if (hasMenu) openMenu else null,
                    onClick = onClick,
                ).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VideoCardThumbnail(
            state = state,
            isUpcoming = video.isUpcoming,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.channelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    VideoCardSheets(
        state = state,
        showChannel = true,
        onRemoveFromCollection = removal?.let { { it.remove(video) } },
        removeFromCollectionLabel = removal?.label,
    )
}

@Composable
internal fun LibraryAlbumCard(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    isDownloaded: Boolean = false,
    modifier: Modifier = Modifier,
    artworkSize: Dp = LibraryShelfArtworkHeight,
    onLongClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .width(artworkSize)
                .focusLift(interactionSource)
                .then(if (onLongClick != null) Modifier.onMenuKey(onLongClick) else Modifier)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.size(artworkSize),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp,
        ) {
            Box {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )

                if (isDownloaded) {
                    MediaIconBadge(
                        icon = Icons.Rounded.OfflinePin,
                        contentDescription = stringResource(R.string.status_downloaded),
                        modifier =
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
