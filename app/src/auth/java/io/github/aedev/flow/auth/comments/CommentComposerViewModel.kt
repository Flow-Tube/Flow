package io.github.aedev.flow.auth.comments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentEditText
import io.github.aedev.flow.data.model.CommentMenuAction
import io.github.aedev.flow.data.model.CommentMenuKind
import io.github.aedev.flow.ui.components.shared.CommentComposerEvents
import io.github.aedev.flow.ui.components.shared.CommentComposerTarget
import io.github.aedev.flow.ui.components.shared.CommentText
import io.github.aedev.flow.ui.components.shared.PostedComment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PostState {
    IDLE,
    POSTING,
    POSTED,
    FAILED,
}

@HiltViewModel
class CommentComposerViewModel
    @Inject
    constructor(
        private val comments: YouTubeComments,
        private val drafts: CommentDrafts,
        accounts: YouTubeAccounts,
    ) : ViewModel() {
        val avatarUrl: StateFlow<String?> =
            accounts.state
                .map { (it as? SessionState.Active)?.session?.display?.avatarUrl }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        private val _state = MutableStateFlow(PostState.IDLE)
        val state: StateFlow<PostState> = _state.asStateFlow()

        fun draft(target: CommentComposerTarget): String = drafts[target.key] ?: target.edit?.text.orEmpty()

        fun saveDraft(
            target: CommentComposerTarget,
            text: String,
        ) {
            drafts[target.key] = if (text == target.edit?.text) "" else text
        }

        /**
         * Sends [text] as a comment on the target's video, a reply or an edit. [onSent] clears the field; the list shows
         * what was written at once when YouTube's answer carries it.
         */
        fun send(
            target: CommentComposerTarget,
            text: String,
            events: CommentComposerEvents,
            onSent: () -> Unit,
        ) {
            val written = text.trim()
            if (_state.value == PostState.POSTING || written.isEmpty()) return
            _state.value = PostState.POSTING
            viewModelScope.launch {
                val sent = send(target, written)
                val comment = sent?.comment
                val editing = target.editing
                when {
                    sent == null -> Unit
                    editing != null -> events.onEdited(editing, CommentText(comment?.text ?: written, comment?.richText))
                    comment != null -> events.onPosted(PostedComment(target.videoId, target.replyTo?.threadId, comment))
                }
                _state.value =
                    when {
                        sent == null -> PostState.FAILED
                        editing == null && comment == null -> PostState.POSTED
                        else -> PostState.IDLE
                    }
                if (sent != null) {
                    drafts[target.key] = ""
                    onSent()
                }
            }
        }

        private suspend fun send(
            target: CommentComposerTarget,
            text: String,
        ): YouTubeComments.Sent? {
            val edit = target.editAction
            val replyParams = target.replyTo?.replyParams
            return when {
                edit != null -> comments.edit(target.videoId, edit.action, text, isReply = edit.edit?.isReply == true)
                replyParams != null -> comments.reply(target.videoId, replyParams, text)
                else -> comments.comment(target.videoId, text)
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

/** A reply's id is its thread's and its own, joined by a dot. */
private val Comment.threadId: String get() = id.substringBefore('.')

internal val CommentComposerTarget.editAction: CommentMenuAction?
    get() = editing?.menuActions?.firstOrNull { it.kind == CommentMenuKind.EDIT }

internal val CommentComposerTarget.edit: CommentEditText? get() = editAction?.edit

/** What a draft is for: the video itself, one reply, or one edit. */
internal val CommentComposerTarget.key: String
    get() =
        when {
            editing != null -> "$videoId/edit/${editing.id}"
            replyTo != null -> "$videoId/reply/${replyTo.id}"
            else -> videoId
        }
