package io.github.aedev.flow.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuAction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

/** Liking, replying to and writing comments as the signed-in account, which another build adds. */
interface CommentAccount {
    /** True while an account is signed in, so the comment sheet offers its actions. */
    val canComment: StateFlow<Boolean>

    /** Likes or unlikes [comment] with its own tokens; false when YouTube refused. */
    suspend fun setLiked(
        comment: Comment,
        liked: Boolean,
    ): Boolean

    /** Carries out one of a comment's own action tokens, such as a heart or a pin; false when YouTube refused. */
    suspend fun perform(action: String): Boolean

    /** The field a comment is written in, for [target]. */
    @Composable
    fun Composer(
        target: CommentComposerTarget,
        events: CommentComposerEvents,
        modifier: Modifier,
    )
}

/**
 * What is being written on [videoId]: a comment, a reply to [replyTo], or a new text for [editing]. [positionMs] reads
 * the playback time to add to the text, null where nothing plays.
 */
@Stable
class CommentComposerTarget(
    val videoId: String,
    val replyTo: Comment? = null,
    val editing: Comment? = null,
    val positionMs: (() -> Long)? = null,
)

/** [onDone] leaves the reply or edit; [onWriting] says whether the viewer is in the middle of writing. */
@Stable
class CommentComposerEvents(
    val onDone: () -> Unit,
    val onPosted: (posted: PostedComment) -> Unit,
    val onEdited: (comment: Comment, text: CommentText) -> Unit,
    val onWriting: (Boolean) -> Unit,
)

/** What a comment row may do for the viewer; absent on builds and sessions that cannot act. */
@Stable
class CommentActions(
    val setLiked: (comment: Comment, liked: Boolean, onDone: (Boolean) -> Unit) -> Unit,
    val reply: (Comment) -> Unit,
    val setHearted: (comment: Comment, hearted: Boolean) -> Unit = { _, _ -> },
    val runMenu: (comment: Comment, action: CommentMenuAction) -> Unit = { _, _ -> },
)

val LocalCommentActions = staticCompositionLocalOf<CommentActions?> { null }

@HiltViewModel
class CommentAccountViewModel
    @Inject
    constructor(
        account: Optional<CommentAccount>,
    ) : ViewModel() {
        val account: CommentAccount? = account.orElse(null)

        private val _edits = MutableStateFlow(CommentEdits())
        val edits: StateFlow<CommentEdits> = _edits.asStateFlow()

        private val _refused = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Emits when YouTube refused a heart or a menu action, which the edits have already undone. */
        val refused: SharedFlow<Unit> = _refused.asSharedFlow()

        fun addPosted(posted: PostedComment) = _edits.update { it.copy(posted = it.posted + posted) }

        fun setText(
            comment: Comment,
            text: CommentText,
        ) = _edits.update { it.copy(rewritten = it.rewritten + (comment.id to text)) }

        fun setHearted(
            comment: Comment,
            hearted: Boolean,
        ) {
            val account = account ?: return
            val token = (if (hearted) comment.heartAction else comment.unheartAction) ?: return
            val before = _edits.value.hearted[comment.id]
            _edits.update { it.copy(hearted = it.hearted + (comment.id to hearted)) }
            viewModelScope.launch {
                if (account.perform(token)) return@launch
                _edits.update { it.copy(hearted = if (before == null) it.hearted - comment.id else it.hearted + (comment.id to before)) }
                _refused.tryEmit(Unit)
            }
        }

        fun runMenu(
            comment: Comment,
            action: CommentMenuAction,
        ) {
            val account = account ?: return
            viewModelScope.launch {
                if (account.perform(action.action)) {
                    _edits.update { it.after(comment, action.kind) }
                } else {
                    _refused.tryEmit(Unit)
                }
            }
        }

        fun setLiked(
            comment: Comment,
            liked: Boolean,
            onDone: (Boolean) -> Unit,
        ) {
            val account = account ?: return onDone(false)
            viewModelScope.launch { onDone(account.setLiked(comment, liked)) }
        }
    }
