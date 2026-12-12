package io.github.aedev.flow.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.model.Comment
import kotlinx.coroutines.flow.StateFlow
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

    /** The field a comment on [videoId] is written in, or a reply to [replyTo] when it is set. */
    @Composable
    fun Composer(
        videoId: String,
        replyTo: Comment?,
        onClearReply: () -> Unit,
        modifier: Modifier,
    )
}

/** What a comment row may do for the viewer; absent on builds and sessions that cannot act. */
@Stable
class CommentActions(
    val setLiked: (comment: Comment, liked: Boolean, onDone: (Boolean) -> Unit) -> Unit,
    val reply: (Comment) -> Unit,
)

val LocalCommentActions = staticCompositionLocalOf<CommentActions?> { null }

@HiltViewModel
class CommentAccountViewModel
    @Inject
    constructor(
        account: Optional<CommentAccount>,
    ) : ViewModel() {
        val account: CommentAccount? = account.orElse(null)

        fun setLiked(
            comment: Comment,
            liked: Boolean,
            onDone: (Boolean) -> Unit,
        ) {
            val account = account ?: return onDone(false)
            viewModelScope.launch { onDone(account.setLiked(comment, liked)) }
        }
    }
