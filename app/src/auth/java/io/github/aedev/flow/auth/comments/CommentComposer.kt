package io.github.aedev.flow.auth.comments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.ui.AccountAvatar
import io.github.aedev.flow.auth.ui.AvatarSize
import io.github.aedev.flow.data.model.Comment

private const val COMPOSER_MAX_LINES = 4

/**
 * Writes a comment on the video, or a reply once a comment's Reply was tapped: the account's picture, a field with a
 * button that adds the current playback time when [positionMs] is known, and a row of quick emoji.
 */
@Composable
internal fun CommentComposer(
    videoId: String,
    replyTo: Comment?,
    onClearReply: () -> Unit,
    positionMs: (() -> Long)?,
    modifier: Modifier = Modifier,
    viewModel: CommentComposerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val avatarUrl by viewModel.avatarUrl.collectAsStateWithLifecycle()
    var text by rememberSaveable(videoId, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val posting = state == PostState.POSTING
    Column(modifier = modifier.imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (replyTo != null) ReplyingTo(replyTo, onClearReply)
        QuickEmoji(enabled = !posting, onPick = { text = text.inserting(it) })
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountAvatar(avatarUrl, AvatarSize.Menu)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.auth_comment_hint)) },
                maxLines = COMPOSER_MAX_LINES,
                enabled = !posting,
                shape = MaterialTheme.shapes.extraLarge,
                trailingIcon = positionMs?.let { position -> { TimestampButton(position) { text = text.inserting(it) } } },
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = {
                    viewModel.post(videoId, text.text, replyTo) {
                        text = TextFieldValue()
                        onClearReply()
                    }
                },
                enabled = text.text.isNotBlank() && !posting,
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.auth_comment_send))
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

@Composable
private fun ReplyingTo(
    replyTo: Comment,
    onClearReply: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.auth_comment_replying_to, replyTo.author),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClearReply) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
        }
    }
}

@Composable
private fun QuickEmoji(
    enabled: Boolean,
    onPick: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        stringArrayResource(R.array.auth_comment_quick_emoji).forEach { emoji ->
            TextButton(onClick = { onPick(emoji) }, enabled = enabled, contentPadding = PaddingValues(0.dp)) {
                Text(emoji, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

/** The playback time now, added to the text as YouTube links it: `m:ss`, or `h:mm:ss` past the first hour. */
@Composable
private fun TimestampButton(
    positionMs: () -> Long,
    onInsert: (String) -> Unit,
) {
    val time = commentTimestamp(positionMs())
    TextButton(
        onClick = { onInsert(commentTimestamp(positionMs())) },
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.padding(end = 4.dp),
    ) {
        Text(time, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.auth_comment_add_time), modifier = Modifier.size(16.dp))
    }
}

/** [this] with [insert] at the cursor, spaced from the words around it, and the cursor after it. */
internal fun TextFieldValue.inserting(insert: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val before = text.substring(0, start)
    val after = text.substring(end)
    val lead = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
    val trail = if (after.isEmpty() || !after.first().isWhitespace()) " " else ""
    val added = lead + insert + trail
    return TextFieldValue(before + added + after, TextRange(start + added.length))
}

/** ASCII digits always: YouTube links a timestamp in a comment only when it reads as one. */
internal fun commentTimestamp(positionMs: Long): String {
    val total = (positionMs / 1_000).coerceAtLeast(0)
    val hours = total / 3_600
    val minutes = total % 3_600 / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
