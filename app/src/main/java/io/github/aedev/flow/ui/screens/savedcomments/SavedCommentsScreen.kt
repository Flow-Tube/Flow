package io.github.aedev.flow.ui.screens.savedcomments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.ui.components.layout.LocalFlowBottomInsets
import io.github.aedev.flow.ui.components.layout.floatAboveBottomChrome
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.shared.savedcomments.sharedCommentSavesViewModel
import kotlinx.coroutines.launch

/** Every comment kept on this device. One opens what it was written under, with its comments on Saved. */
@Composable
internal fun SavedCommentsScreen(
    onBackClick: () -> Unit,
    onOpen: (SavedCommentTarget) -> Unit,
    viewModel: SavedCommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saves = sharedCommentSavesViewModel()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val removedLabel = stringResource(R.string.saved_comment_removed)
    val undoLabel = stringResource(R.string.action_undo)

    fun remove(comment: SavedComment) {
        viewModel.delete(comment)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(message = removedLabel, actionLabel = undoLabel)
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(comment)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = { FlowTopBar(title = stringResource(R.string.saved_comments_title), onBack = onBackClick) },
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.floatAboveBottomChrome(LocalFlowBottomInsets.current)) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SavedCommentsList(
                state = state,
                onQueryChange = viewModel::setQuery,
                onOpen = { comment ->
                    saves.openOnSaved(comment.target.id)
                    onOpen(comment.target)
                },
                onRemove = ::remove,
            )
        }
    }
}
