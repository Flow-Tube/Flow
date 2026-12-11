package io.github.aedev.flow.ui.components.shared

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R

private val CandidateSize: Dp = 96.dp
private val CandidateGridMaxHeight: Dp = 420.dp
private val SheetBottomPadding: Dp = 24.dp
private val GridPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private val GridSpacing: Dp = 8.dp
private const val MAIN_ROWS = 3

/** An entry of the playlist whose cover can become the playlist's. */
@Immutable
data class CoverCandidate(
    val id: String,
    val title: String,
    val thumbnailUrl: String,
)

/** What a cover sheet says, for songs or for videos. */
@Immutable
data class CollectionCoverLabels(
    val automaticSupporting: String,
    val fromEntries: String,
    val entriesIcon: ImageVector,
)

/**
 * Picks a playlist's cover: the automatic one (its first entry's), one of its entries' covers, or an
 * image from the device. [hasCustomCover] marks Automatic as the current choice when false.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionCoverSheet(
    automaticCover: String?,
    hasCustomCover: Boolean,
    candidates: List<CoverCandidate>,
    labels: CollectionCoverLabels,
    placeholder: ImageVector,
    onAutomatic: () -> Unit,
    onCandidate: (CoverCandidate) -> Unit,
    onImage: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    var pickingEntry by rememberSaveable { mutableStateOf(false) }
    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { image ->
            if (image != null) {
                onImage(image)
                onDismiss()
            }
        }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFlowSheetState(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        FlowSheetHeader(
            title = if (pickingEntry) labels.fromEntries else stringResource(R.string.playlist_cover),
            onClose = null,
            onBack = if (pickingEntry) ({ pickingEntry = false }) else null,
            showDragHandle = false,
        )
        if (pickingEntry) {
            CoverCandidateGrid(candidates, placeholder) { candidate ->
                onCandidate(candidate)
                onDismiss()
            }
        } else {
            FlowRowGroup(modifier = Modifier.padding(bottom = SheetBottomPadding)) {
                FlowNavRow(
                    title = stringResource(R.string.playlist_cover_automatic),
                    supportingText = labels.automaticSupporting,
                    onClick = {
                        if (hasCustomCover) onAutomatic()
                        onDismiss()
                    },
                    selected = !hasCustomCover,
                    showChevron = false,
                    shape = flowRowGroupShape(0, MAIN_ROWS),
                    leadingContent = { ArtworkThumbnail(thumbnailUrl = automaticCover, placeholder = placeholder) },
                    trailingContent =
                        if (hasCustomCover) {
                            null
                        } else {
                            { Icon(Icons.Rounded.Check, contentDescription = null) }
                        },
                )
                FlowNavRow(
                    title = labels.fromEntries,
                    supportingText = stringResource(R.string.playlist_cover_from_playlist),
                    onClick = { pickingEntry = true },
                    enabled = candidates.isNotEmpty(),
                    shape = flowRowGroupShape(1, MAIN_ROWS),
                    leadingIcon = labels.entriesIcon,
                )
                FlowNavRow(
                    title = stringResource(R.string.playlist_cover_image),
                    supportingText = stringResource(R.string.playlist_cover_image_supporting),
                    onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shape = flowRowGroupShape(2, MAIN_ROWS),
                    leadingIcon = Icons.Rounded.AddPhotoAlternate,
                )
            }
        }
    }
}

@Composable
private fun CoverCandidateGrid(
    candidates: List<CoverCandidate>,
    placeholder: ImageVector,
    onPick: (CoverCandidate) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CandidateSize),
        modifier = Modifier.fillMaxWidth().heightIn(max = CandidateGridMaxHeight).padding(bottom = SheetBottomPadding),
        contentPadding = GridPadding,
        horizontalArrangement = Arrangement.spacedBy(GridSpacing),
        verticalArrangement = Arrangement.spacedBy(GridSpacing),
    ) {
        items(candidates, key = { it.id }) { candidate ->
            Box(contentAlignment = Alignment.Center) {
                ArtworkThumbnail(
                    thumbnailUrl = candidate.thumbnailUrl,
                    size = CandidateSize,
                    placeholder = placeholder,
                    shape = MaterialTheme.shapes.medium,
                    modifier =
                        Modifier
                            .clip(MaterialTheme.shapes.medium)
                            .semantics { contentDescription = candidate.title }
                            .clickable { onPick(candidate) },
                )
            }
        }
    }
}
