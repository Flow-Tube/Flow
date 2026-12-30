package io.github.aedev.flow.ui.components.shared

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.innertube.pages.VideoCommentSort
import io.github.aedev.flow.ui.components.shared.savedcomments.CommentSaves

private val HeaderButtonSize = 40.dp

/**
 * The comments sheet's title, with its sort chips or its search field under it. Not [FlowSheetHeader]:
 * the chips sit inside the same padding and above the divider, which no header parameter can express.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentsSheetHeader(
    selectedFilter: CommentSortFilter,
    sortOptions: List<VideoCommentSort>,
    sortNote: String?,
    totalText: String?,
    showTimed: Boolean,
    timedFollow: CommentsTimedFollow?,
    onFilterChanged: (CommentSortFilter) -> Unit,
    onClose: () -> Unit,
    dragModifier: Modifier,
    saves: CommentSaves?,
    search: CommentSearchState?,
    foundCount: Int,
    loadedCount: Int,
) {
    val searchOpen = search?.isOpen == true
    Column(modifier = dragModifier) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            BottomSheetDefaults.DragHandle()
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.comments),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!totalText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = totalText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (search != null && !searchOpen) {
                    IconButton(onClick = search::open, modifier = Modifier.size(HeaderButtonSize)) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.comments_search))
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(HeaderButtonSize),
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                }
            }
            if (search != null && searchOpen) {
                CommentSearchBar(search, foundCount, loadedCount, Modifier.padding(top = 2.dp))
            } else {
                CommentSortChips(
                    selected = selectedFilter,
                    onSelect = onFilterChanged,
                    sortOptions = sortOptions,
                    showTimed = showTimed,
                    note = sortNote,
                    saves = saves,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (selectedFilter == CommentSortFilter.TIMED && timedFollow != null && !searchOpen) {
            CommentsTimedFollowRow(timedFollow)
        }
        HorizontalDivider(
            color =
                MaterialTheme.colorScheme.outlineVariant
                    .copy(alpha = FlowSheetHeaderDefaults.DividerAlpha),
        )
    }
}

@Composable
private fun CommentSearchBar(
    search: CommentSearchState,
    foundCount: Int,
    loadedCount: Int,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(search) { focusRequester.requestFocus() }
    BackHandler(onBack = search::close)
    Column(modifier = modifier) {
        FlowSearchField(
            query = search.query,
            onQueryChange = { search.query = it },
            placeholder = stringResource(R.string.comments_search),
            modifier = Modifier.fillMaxWidth(),
            focusRequester = focusRequester,
            releaseFocusWithKeyboard = true,
            leadingIcon = {
                IconButton(onClick = search::close, modifier = Modifier.size(HeaderButtonSize)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.comments_search_close))
                }
            },
        )
        Text(
            text =
                if (search.isSearching) {
                    pluralStringResource(R.plurals.comments_search_matches, foundCount, foundCount, loadedCount)
                } else {
                    stringResource(R.string.comments_search_note)
                },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
