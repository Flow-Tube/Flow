package io.github.aedev.flow.ui.components.search

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.SearchHistoryItem
import io.github.aedev.flow.ui.components.layout.LocalFlowSnackbarHostState
import kotlinx.coroutines.launch

/**
 * Removes a recent search with [onDelete] and offers Undo in the app's snackbar, which hands the same
 * search to [onRestore] so it returns to its place. The returned function stays the same instance.
 */
@Composable
fun rememberSearchHistoryRemoval(
    onDelete: (SearchHistoryItem) -> Unit,
    onRestore: (SearchHistoryItem) -> Unit,
): (SearchHistoryItem) -> Unit {
    val snackbar = LocalFlowSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val message by rememberUpdatedState(stringResource(R.string.search_history_removed))
    val undo by rememberUpdatedState(stringResource(R.string.undo))
    val currentDelete by rememberUpdatedState(onDelete)
    val currentRestore by rememberUpdatedState(onRestore)
    return remember(snackbar, scope) {
        { item ->
            currentDelete(item)
            if (snackbar != null) {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) currentRestore(item)
                }
            }
        }
    }
}
