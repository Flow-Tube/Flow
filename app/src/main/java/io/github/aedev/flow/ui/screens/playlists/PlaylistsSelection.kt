package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.ui.components.shared.CollectionEditDialog
import io.github.aedev.flow.ui.components.shared.FlowSelectionAction
import io.github.aedev.flow.ui.components.shared.FlowSelectionToolbar

private const val MIN_TO_MERGE = 2
private const val ORDER_MAX_LINES = 4

/** The playlists picked on the page, in the order they were tapped, which is the order they merge in. */
@Immutable
internal data class PlaylistSelection(
    val active: Boolean = false,
    val ids: List<String> = emptyList(),
) {
    fun toggled(id: String) = PlaylistSelection(active = true, ids = if (id in ids) ids - id else ids + id)

    /** Whether [id] is picked, or null while the page is not picking. */
    fun stateOf(id: String): Boolean? = if (active) id in ids else null

    /** The picked playlists among [shown]: one a filter hides is not merged. */
    fun among(shown: List<PlaylistInfo>): List<PlaylistInfo> {
        val byId = shown.associateBy { it.id }
        return ids.mapNotNull(byId::get)
    }

    companion object {
        val Saver =
            listSaver<PlaylistSelection, Any>(
                save = { listOf(it.active) + it.ids },
                restore = { saved -> PlaylistSelection(saved.first() as Boolean, saved.drop(1).map { it as String }) },
            )
    }
}

@Composable
internal fun PlaylistSelectionBox(
    selected: Boolean,
    onToggle: () -> Unit,
    tint: Color?,
) {
    Checkbox(
        checked = selected,
        onCheckedChange = { onToggle() },
        colors =
            if (tint != null) {
                CheckboxDefaults.colors(checkedColor = tint, uncheckedColor = tint, checkmarkColor = MaterialTheme.colorScheme.surface)
            } else {
                CheckboxDefaults.colors()
            },
    )
}

@Composable
internal fun PlaylistsSelectionToolbar(
    visible: Boolean,
    count: Int,
    onMerge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowSelectionToolbar(
        visible = visible,
        summary = pluralStringResource(R.plurals.selected_count_template, count, count),
        actions =
            listOf(
                FlowSelectionAction(
                    icon = Icons.AutoMirrored.Rounded.CallMerge,
                    label = stringResource(R.string.playlists_merge),
                    enabled = count >= MIN_TO_MERGE,
                    onClick = onMerge,
                ),
            ),
        modifier = modifier,
    )
}

/** Names the playlist [playlists] are merged into, and asks whether they stay. */
@Composable
internal fun MergePlaylistsDialog(
    playlists: List<PlaylistInfo>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, deleteOriginals: Boolean) -> Unit,
) {
    var deleteOriginals by rememberSaveable { mutableStateOf(false) }
    CollectionEditDialog(
        title = stringResource(R.string.playlists_merge),
        confirmLabel = stringResource(R.string.playlists_merge_confirm),
        icon = Icons.AutoMirrored.Rounded.CallMerge,
        showDescription = false,
        onDismiss = onDismiss,
        onConfirm = { name, description -> onConfirm(name.trim(), description, deleteOriginals) },
    ) {
        Text(
            text = stringResource(R.string.playlists_merge_order, playlists.joinToString { it.name }),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = ORDER_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = deleteOriginals, role = Role.Checkbox, onValueChange = { deleteOriginals = it }),
        ) {
            Checkbox(
                checked = deleteOriginals,
                onCheckedChange = null,
                modifier = Modifier.minimumInteractiveComponentSize(),
            )
            Text(text = stringResource(R.string.playlists_merge_delete_originals), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
