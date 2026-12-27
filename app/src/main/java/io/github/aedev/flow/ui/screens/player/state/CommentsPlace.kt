package io.github.aedev.flow.ui.screens.player.state

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import io.github.aedev.flow.ui.components.shared.CommentThreadState

/**
 * Where a video's comments were left: the scroll, the open threads and the sort. It is held above the
 * player, which leaves composition while the video plays as the audio bar (#2865), and kept for as long
 * as the same video stays open.
 */
@Stable
class CommentsPlace {
    var videoId: String? = null
        private set

    var listState by mutableStateOf(LazyListState())
        private set
    val threads = CommentThreadState()
    var sort by mutableStateOf(CommentSortFilter.TOP)

    /** Starts over for [videoId], unless it is the video this place already belongs to. */
    fun resetFor(videoId: String) {
        if (videoId == this.videoId) return
        this.videoId = videoId
        sort = CommentSortFilter.TOP
        resetScroll()
    }

    /** Back to the top with every thread closed, as a new sort needs. */
    fun resetScroll() {
        listState = LazyListState()
        threads.clear()
    }

    /** Forgets the video, so opening it again later starts at the top. */
    fun clear() {
        videoId = null
        sort = CommentSortFilter.TOP
        resetScroll()
    }
}
