package io.github.aedev.flow.auth.comments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Comment

private const val COMPOSER_MAX_LINES = 4

/** Writes a comment on the video, or a reply once a comment's Reply was tapped. */
@Composable
internal fun CommentComposer(
    videoId: String,
    replyTo: Comment?,
    onClearReply: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommentComposerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var text by rememberSaveable(videoId) { mutableStateOf("") }
    Column(modifier = modifier.imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (replyTo != null) {
            InputChip(
                selected = true,
                onClick = onClearReply,
                label = { Text(stringResource(R.string.auth_comment_replying_to, replyTo.author)) },
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.auth_comment_hint)) },
                maxLines = COMPOSER_MAX_LINES,
                enabled = state != PostState.POSTING,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    viewModel.post(videoId, text, replyTo) {
                        text = ""
                        onClearReply()
                    }
                },
                enabled = text.isNotBlank() && state != PostState.POSTING,
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.auth_comment_send))
            }
        }
        val status =
            when (state) {
                PostState.POSTED -> R.string.auth_comment_posted
                PostState.FAILED -> R.string.auth_comment_failed
                else -> null
            }
        if (status != null) {
            Text(
                text = stringResource(status),
                style = MaterialTheme.typography.bodySmall,
                color = if (state == PostState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}
