package io.github.aedev.flow.ui.components.shared.savedcomments

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentsRepository
import io.github.aedev.flow.data.model.Comment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Saves and forgets comments for every surface that shows them, outliving the sheet the tap came from. */
@HiltViewModel
class CommentSavesViewModel
    @Inject
    constructor(
        private val savedComments: SavedCommentsRepository,
    ) : ViewModel() {
        fun savedFor(targetId: String): Flow<List<SavedComment>> = savedComments.observeFor(targetId)

        fun toggle(
            comment: Comment,
            target: SavedCommentTarget,
            onFirstSave: () -> Unit,
        ) {
            viewModelScope.launch { if (savedComments.toggle(comment, target)) onFirstSave() }
        }
    }

/** The activity's one [CommentSavesViewModel]: the player, Shorts and posts all save through it. */
@Composable
internal fun sharedCommentSavesViewModel(): CommentSavesViewModel {
    val activity = LocalContext.current as? ComponentActivity
    return if (activity != null) hiltViewModel(activity) else hiltViewModel()
}
