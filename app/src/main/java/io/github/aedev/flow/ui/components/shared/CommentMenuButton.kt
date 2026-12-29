package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuAction
import io.github.aedev.flow.data.model.CommentMenuKind

/**
 * YouTube's own menu on a comment, such as pin, delete or hide the author, in YouTube's words. An entry that asks
 * first in YouTube asks first here too, with YouTube's question.
 */
@Composable
internal fun CommentMenuButton(
    comment: Comment,
    onRun: (CommentMenuAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<CommentMenuAction?>(null) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(MenuButtonSize)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options), modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            comment.menuActions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = action.kind.icon?.let { icon -> { Icon(icon, contentDescription = null) } },
                    onClick = {
                        expanded = false
                        if (action.confirm != null) confirming = action else onRun(action)
                    },
                )
            }
        }
    }
    confirming?.let { action ->
        val confirm = action.confirm
        FlowAlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(confirm?.title ?: action.label) },
            text = confirm?.message?.let { message -> { Text(message) } },
            confirmButton = {
                TextButton(onClick = {
                    confirming = null
                    onRun(action)
                }) { Text(confirm?.confirmLabel ?: action.label) }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val CommentMenuKind.icon: ImageVector?
    get() =
        when (this) {
            CommentMenuKind.PIN, CommentMenuKind.UNPIN -> Icons.Outlined.PushPin
            CommentMenuKind.DELETE -> Icons.Outlined.Delete
            CommentMenuKind.HIDE_AUTHOR -> Icons.Outlined.Block
            CommentMenuKind.EDIT -> Icons.Outlined.Edit
            CommentMenuKind.OTHER -> null
        }

private val MenuButtonSize = 32.dp
