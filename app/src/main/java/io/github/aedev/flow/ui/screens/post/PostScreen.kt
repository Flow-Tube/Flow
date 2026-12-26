package io.github.aedev.flow.ui.screens.post

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import io.github.aedev.flow.ui.components.shared.FlowErrorState
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.MediaPostCard
import io.github.aedev.flow.ui.components.shared.MediaPostCommentsSheet
import io.github.aedev.flow.ui.components.shared.rememberPostShareAction
import io.github.aedev.flow.ui.components.shared.savedcomments.OpenOnSavedCommentsEffect

private val PostMaxWidth = 760.dp

/** A single community post opened from a `/post/` link, in the same card and comments sheet as the posts lists. */
@Composable
internal fun PostScreen(
    onBack: () -> Unit,
    onVideoClick: (Video) -> Unit,
    onChannelClick: (String) -> Unit,
    viewModel: PostViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val share = rememberPostShareAction()
    var commentsOpenOn by rememberSaveable { mutableStateOf(CommentSortFilter.TOP) }
    LaunchedEffect(Unit) { viewModel.load() }
    val loadedPost = (state as? PostUiState.Loaded)?.post
    OpenOnSavedCommentsEffect(loadedPost?.id) {
        commentsOpenOn = CommentSortFilter.SAVED
        loadedPost?.let(viewModel.comments::open)
    }

    Scaffold(
        topBar = { FlowTopBar(title = stringResource(R.string.post_title), onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                PostUiState.Loading -> {
                    FlowLoadingIndicator()
                }

                PostUiState.Failed -> {
                    FlowErrorState(error = stringResource(R.string.post_load_failed), onRetry = viewModel::load)
                }

                is PostUiState.Loaded -> {
                    val post = current.post
                    LazyColumn(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        item(key = post.id) {
                            MediaPostCard(
                                post = post,
                                onAuthorClick = { post.authorChannelId?.let(onChannelClick) },
                                onCommentsClick = {
                                    commentsOpenOn = CommentSortFilter.TOP
                                    viewModel.comments.open(post)
                                },
                                onShareClick = { share(post) },
                                onVideoClick = onVideoClick,
                                showDivider = false,
                                modifier = Modifier.fillMaxWidth().widthIn(max = PostMaxWidth),
                            )
                        }
                    }
                }
            }
        }
    }

    MediaPostCommentsSheet(loader = viewModel.comments, onAuthorClick = onChannelClick, openOn = commentsOpenOn)
}
