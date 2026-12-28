package io.github.aedev.flow.ui.screens.savedcomments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import io.github.aedev.flow.data.comments.SavedCommentsRepository
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class SavedCommentsUiState(
    /** Null until the comments have been read once. */
    val all: List<SavedComment>? = null,
    val visible: List<SavedComment> = emptyList(),
    val query: String = "",
)

@HiltViewModel
internal class SavedCommentsViewModel
    @Inject
    constructor(
        private val savedComments: SavedCommentsRepository,
    ) : ViewModel() {
        private val query = MutableStateFlow("")

        val uiState: StateFlow<SavedCommentsUiState> =
            combine(savedComments.observeAll(), query) { all, query ->
                SavedCommentsUiState(all = all, visible = all.matching(query), query = query)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), SavedCommentsUiState())

        fun setQuery(value: String) {
            query.value = value
        }

        fun delete(comment: SavedComment) {
            viewModelScope.launch { savedComments.delete(comment.id) }
        }

        fun restore(comment: SavedComment) {
            viewModelScope.launch { savedComments.restore(comment) }
        }

        private companion object {
            const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
        }
    }

/** The comments whose words, author, title or channel hold every word of [query]. */
internal fun List<SavedComment>.matching(query: String): List<SavedComment> {
    val words = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
    if (words.isEmpty()) return this
    return filter { comment ->
        val fields = listOf(comment.text, comment.authorName, comment.target.title, comment.target.channelName)
        words.all { word -> fields.any { it.contains(word, ignoreCase = true) } }
    }
}

internal fun SavedCommentTarget.toVideo(): Video =
    Video(
        id = id,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = durationSeconds,
        viewCount = 0,
        uploadDate = "",
        timestamp = 0L,
        isShort = kind == SavedCommentTargetKind.Short,
    )
