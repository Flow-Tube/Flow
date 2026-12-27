package io.github.aedev.flow.auth.comments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.ui.AccountAvatar
import io.github.aedev.flow.ui.components.shared.CommentComposerEvents
import io.github.aedev.flow.ui.components.shared.CommentComposerTarget
import io.github.aedev.flow.ui.components.shared.ReleaseFocusWhenKeyboardCloses

private const val COMPOSER_MAX_LINES = 4

/**
 * Writes a comment on the video, a reply once a comment's Reply was tapped, or a new text for the viewer's own comment.
 * At rest it is one slim pill beside the account's picture. Tapping it, or replying, opens it: the pill grows with the
 * text, and the quick emoji, the button that adds the current playback time and Send appear. Leaving it empty closes it
 * again. What was typed is kept until it is sent.
 */
@Composable
internal fun CommentComposer(
    target: CommentComposerTarget,
    events: CommentComposerEvents,
    modifier: Modifier = Modifier,
    viewModel: CommentComposerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val avatarUrl by viewModel.avatarUrl.collectAsStateWithLifecycle()
    var text by remember(target.key) {
        val draft = viewModel.draft(target)
        mutableStateOf(TextFieldValue(draft, TextRange(draft.length)))
    }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val posting = state == PostState.POSTING
    val answering = target.replyTo != null || target.editing != null
    val open = focused || text.text.isNotEmpty() || answering
    val changed = text.text.isNotBlank() && text.text != target.edit?.text
    val change: (TextFieldValue) -> Unit = {
        text = it
        viewModel.saveDraft(target, it.text)
    }
    LaunchedEffect(target.key) { if (answering) focusRequester.requestFocus() }
    ReleaseFocusWhenKeyboardCloses()
    val writing = focused || changed
    LaunchedEffect(writing) { events.onWriting(writing) }
    DisposableEffect(events) { onDispose { events.onWriting(false) } }
    Column(modifier = modifier.imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (answering) {
            val label = target.replyTo?.let { stringResource(R.string.auth_comment_replying_to, it.author) }
            WritingFor(label ?: stringResource(R.string.auth_comment_editing)) {
                viewModel.saveDraft(target, "")
                events.onDone()
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            QuickEmoji(enabled = !posting, onPick = { change(text.inserting(it)) })
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = if (open) 8.dp else 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.height(PillHeight), contentAlignment = Alignment.Center) { AccountAvatar(avatarUrl, AvatarSize) }
            CommentPill(
                text = text,
                onTextChange = change,
                enabled = !posting,
                onFocusChange = { focused = it },
                focusRequester = focusRequester,
                trailing = target.positionMs?.takeIf { open }?.let { at -> { TimestampButton(at) { change(text.inserting(it)) } } },
                modifier = Modifier.weight(1f),
            )
            if (open) {
                FilledIconButton(
                    onClick = {
                        viewModel.send(target, text.text, events) {
                            text = TextFieldValue()
                            focusManager.clearFocus()
                            events.onDone()
                        }
                    },
                    enabled = changed && !posting,
                    modifier = Modifier.size(PillHeight),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.auth_comment_send),
                        modifier = Modifier.size(SendIconSize),
                    )
                }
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

/** Material's text fields are at least 56 dp tall, so the pill is a plain field on a themed surface, as in FlowSearchField. */
@Composable
private fun CommentPill(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    enabled: Boolean,
    onFocusChange: (Boolean) -> Unit,
    focusRequester: FocusRequester,
    trailing: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    Surface(
        modifier = modifier.heightIn(min = PillHeight),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            enabled = enabled,
            textStyle = style,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = COMPOSER_MAX_LINES,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { onFocusChange(it.isFocused) },
            decorationBox = { field ->
                Row(
                    modifier = Modifier.heightIn(min = PillHeight).padding(start = 16.dp, end = if (trailing == null) 16.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                        if (text.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.auth_comment_hint),
                                style = style,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        field()
                    }
                    trailing?.invoke()
                }
            },
        )
    }
}

@Composable
private fun WritingFor(
    label: String,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onCancel) {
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

private val AvatarSize = 32.dp
private val PillHeight = 40.dp
private val SendIconSize = 20.dp
