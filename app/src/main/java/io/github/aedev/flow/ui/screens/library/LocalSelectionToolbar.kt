package io.github.aedev.flow.ui.screens.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import io.github.aedev.flow.ui.components.shared.FlowSelectionAction
import io.github.aedev.flow.ui.components.shared.FlowSelectionToolbar

/**
 * The selected ids still on screen: a filter or search that hides a file drops it from the
 * selection too, so the count and the actions cover the same files. Unchanged, it is [selected] itself.
 */
internal fun visibleSelection(
    selected: Set<String>,
    items: List<LocalMediaItem>,
): Set<String> {
    if (selected.isEmpty()) return selected
    val shown = items.mapTo(HashSet()) { it.mediaId }
    return if (shown.containsAll(selected)) selected else selected.intersect(shown)
}

@Composable
internal fun LocalSelectionToolbar(
    visible: Boolean,
    selected: List<LocalMediaItem>,
    onAddToQueue: (List<LocalMediaItem>) -> Unit,
    onShare: (List<LocalMediaItem>) -> Unit,
    onHide: (List<LocalMediaItem>) -> Unit,
    onDelete: (List<LocalMediaItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowSelectionToolbar(
        visible = visible,
        summary = pluralStringResource(R.plurals.selected_count_template, selected.size, selected.size),
        actions =
            listOf(
                FlowSelectionAction(Icons.Outlined.QueuePlayNext, stringResource(R.string.add_to_queue)) { onAddToQueue(selected) },
                FlowSelectionAction(Icons.Outlined.Share, stringResource(R.string.share)) { onShare(selected) },
                FlowSelectionAction(Icons.Outlined.VisibilityOff, stringResource(R.string.local_action_hide)) { onHide(selected) },
                FlowSelectionAction(Icons.Outlined.Delete, stringResource(R.string.action_delete)) { onDelete(selected) },
            ),
        modifier = modifier,
    )
}
