package io.github.aedev.flow.auth.comments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.model.Comment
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
        accounts: YouTubeAccounts,
    ) : ViewModel() {
        val avatarUrl: StateFlow<String?> =
            accounts.state
                .map { (it as? SessionState.Active)?.session?.display?.avatarUrl }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        private val _state = MutableStateFlow(PostState.IDLE)
        val state: StateFlow<PostState> = _state.asStateFlow()

        /** Sends [text] as a comment on [videoId], or as a reply when [replyTo] is set; [onPosted] clears the field. */
        fun post(
            videoId: String,
            text: String,
            replyTo: Comment?,
            onPosted: () -> Unit,
        ) {
            if (_state.value == PostState.POSTING || text.isBlank()) return
            _state.value = PostState.POSTING
            viewModelScope.launch {
                val params = replyTo?.replyParams
                val posted = if (params != null) comments.reply(params, text.trim()) else comments.comment(videoId, text.trim())
                _state.value = if (posted) PostState.POSTED else PostState.FAILED
                if (posted) onPosted()
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
