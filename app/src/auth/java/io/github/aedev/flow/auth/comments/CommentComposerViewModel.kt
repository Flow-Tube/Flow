package io.github.aedev.flow.auth.comments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.model.Comment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    ) : ViewModel() {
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
    }
