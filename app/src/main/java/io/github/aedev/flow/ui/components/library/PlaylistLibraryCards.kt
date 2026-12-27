package io.github.aedev.flow.ui.components.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.ui.components.music.item.MusicCollectionCard
import io.github.aedev.flow.ui.components.shared.ignoreHeldOk

private val SelectionMarkPadding = 8.dp

/** [selected] is null unless the list is picking playlists; its menu, on a long press, can start that. */
@Composable
internal fun MusicPlaylistLibraryCard(
    playlist: PlaylistInfo,
    onClick: () -> Unit,
    onDownload: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onMoveToAccount: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    selected: Boolean? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    val hasActions = onDownload != null || onRename != null || onDelete != null || onMoveToAccount != null || onSelect != null

    Box(modifier = Modifier.fillMaxWidth()) {
        MusicCollectionCard(
            title = playlist.name,
            subtitle = stringResource(R.string.tracks_count_template, playlist.videoCount),
            thumbnailUrl = playlist.thumbnailUrl,
            onClick = onClick,
            onLongClick = if (selected == null && hasActions) ({ showMenu = true }) else null,
            trailingContent =
                selected?.let { checked ->
                    {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.align(Alignment.TopEnd).padding(SelectionMarkPadding),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onClick() })
                        }
                    }
                },
            fillMaxWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )

        PlaylistActionsMenu(
            expanded = showMenu,
            onDismiss = { showMenu = false },
            onDownload = onDownload,
            onRename = onRename,
            onDelete = onDelete,
            onMoveToAccount = onMoveToAccount,
            onSelect = onSelect,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

/** Select, download, rename, moving to the signed-in account and delete for a playlist in the library, offering only what is passed. */
@Composable
internal fun PlaylistActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onDownload: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onMoveToAccount: (() -> Unit)? = null,
    @StringRes moveLabel: Int = R.string.auth_playlist_move_music,
    onSelect: (() -> Unit)? = null,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier.ignoreHeldOk(),
    ) {
        if (onSelect != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.select_videos)) },
                onClick = {
                    onDismiss()
                    onSelect()
                },
                leadingIcon = { Icon(Icons.Default.Checklist, contentDescription = null) },
            )
        }
        if (onDownload != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.download)) },
                onClick = {
                    onDismiss()
                    onDownload()
                },
                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
            )
        }
        if (onRename != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                onClick = {
                    onDismiss()
                    onRename()
                },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
            )
        }
        if (onMoveToAccount != null) {
            DropdownMenuItem(
                text = { Text(stringResource(moveLabel)) },
                onClick = {
                    onDismiss()
                    onMoveToAccount()
                },
                leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
            )
        }
        if (onDelete != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                onClick = {
                    onDismiss()
                    onDelete()
                },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
            )
        }
    }
}
