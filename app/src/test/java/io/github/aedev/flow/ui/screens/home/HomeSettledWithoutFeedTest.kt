package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class HomeSettledWithoutFeedTest {
    private val video = Video("a", "Title", "Channel", "ch", "", 600, 1_000, uploadDate = "1 day ago")

    @Test
    fun `an empty page carries the error instead of staying blank`() {
        val settled = HomeUiState(isLoading = true, isRefreshing = true).settledWithoutFeed("failed")

        assertThat(settled.error).isEqualTo("failed")
        assertThat(settled.isLoading).isFalse()
        assertThat(settled.isRefreshing).isFalse()
        assertThat(settled.hasMorePages).isFalse()
    }

    @Test
    fun `a feed on screen stays, without an error, and can still load more`() {
        val shown = HomeUiState(videos = listOf(video), isFlowFeed = true, isLoading = true, isRefreshing = true)

        assertThat(shown.settledWithoutFeed("failed")).isEqualTo(shown.copy(isLoading = false, isRefreshing = false))
    }
}
