package io.github.aedev.flow.ui.screens.savedcomments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import io.github.aedev.flow.data.comments.toComment
import io.github.aedev.flow.ui.components.layout.flowContentPadding
import io.github.aedev.flow.ui.components.shared.ChannelAvatarImage
import io.github.aedev.flow.ui.components.shared.FlowCommentImage
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowMaxContentWidth
import io.github.aedev.flow.ui.components.shared.FlowSearchField
import io.github.aedev.flow.ui.components.shared.MediaThumbnail
import io.github.aedev.flow.ui.components.shared.formatAuthorName
import io.github.aedev.flow.ui.components.shared.localizedCommentPublishedTime

private val AuthorAvatarSize = 32.dp
private val TargetThumbnailWidth = 80.dp
private val TargetAvatarSize = 40.dp
private const val PREVIEW_LINES = 6

@Composable
internal fun SavedCommentsList(
    state: SavedCommentsUiState,
    onQueryChange: (String) -> Unit,
    onOpen: (SavedComment) -> Unit,
    onRemove: (SavedComment) -> Unit,
) {
    if (!state.all.isNullOrEmpty()) {
        FlowSearchField(
            query = state.query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.saved_comments_search_placeholder),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null) },
            releaseFocusWithKeyboard = true,
        )
    }
    when {
        state.all == null -> {
            FlowLoadingIndicator()
        }

        state.all.isEmpty() -> {
            FlowEmptyState(
                title = stringResource(R.string.no_saved_comments),
                subtitle = stringResource(R.string.saved_comments_empty_body),
                icon = Icons.Outlined.ThumbUp,
            )
        }

        state.visible.isEmpty() -> {
            FlowEmptyState(
                title = stringResource(R.string.saved_comments_no_match),
                icon = Icons.Default.Search,
            )
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = flowContentPadding(horizontal = 12.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(state.visible, key = { it.id }) { comment ->
                    SavedCommentCard(
                        saved = comment,
                        onClick = { onOpen(comment) },
                        onRemove = { onRemove(comment) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedCommentCard(
    saved: SavedComment,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val comment = remember(saved) { saved.toComment() }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.widthIn(max = FlowMaxContentWidth).fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChannelAvatarImage(
                    url = saved.authorAvatarUrl,
                    contentDescription = null,
                    modifier = Modifier.size(AuthorAvatarSize).clip(CircleShape),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatAuthorName(saved.authorName),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = localizedCommentPublishedTime(comment.publishedTime),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Filled.ThumbUp,
                        contentDescription = stringResource(R.string.saved_comment_remove),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (saved.text.isNotBlank()) {
                Text(
                    text = saved.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = PREVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            saved.image?.let { FlowCommentImage(image = it) }
            SavedCommentTargetRow(saved.target)
        }
    }
}

@Composable
private fun SavedCommentTargetRow(target: SavedCommentTarget) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (target.kind == SavedCommentTargetKind.Post) {
            ChannelAvatarImage(
                url = target.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(TargetAvatarSize).clip(CircleShape),
            )
        } else {
            MediaThumbnail(
                videoId = target.id,
                thumbnailUrl = target.thumbnailUrl,
                width = TargetThumbnailWidth,
                durationSeconds = target.durationSeconds.takeIf { it > 0 },
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.title.ifBlank { stringResource(target.kind.fallbackTitleRes) },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (target.channelName.isNotBlank()) {
                Text(
                    text = target.channelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val SavedCommentTargetKind.fallbackTitleRes: Int
    get() = if (this == SavedCommentTargetKind.Post) R.string.post_title else R.string.note_unknown_video
