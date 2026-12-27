package io.github.aedev.flow.ui.screens.player.state

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RestingSidePaneTest {
    @Test
    fun `related videos rest in the pane and carry their own chat entry`() {
        assertThat(resting()).isEqualTo(RestingSidePane(RestingPaneContent.RELATED))
        assertThat(resting(liveChatAvailable = true)).isEqualTo(RestingSidePane(RestingPaneContent.RELATED))
    }

    @Test
    fun `an open live chat column wins over everything else`() {
        assertThat(resting(liveChatAvailable = true, liveChatOpen = true, showRelatedVideos = false))
            .isEqualTo(RestingSidePane(RestingPaneContent.LIVE_CHAT))
        assertThat(resting(liveChatAvailable = false, liveChatOpen = true))
            .isEqualTo(RestingSidePane(RestingPaneContent.RELATED))
    }

    @Test
    fun `with related off the pane shows the description, or the comments once they were left open`() {
        assertThat(resting(showRelatedVideos = false)).isEqualTo(RestingSidePane(RestingPaneContent.DESCRIPTION))
        assertThat(resting(showRelatedVideos = false, commentsKeptOpen = true))
            .isEqualTo(RestingSidePane(RestingPaneContent.COMMENTS))
        assertThat(resting(showRelatedVideos = false, commentsKeptOpen = true, commentsEnabled = false))
            .isEqualTo(RestingSidePane(RestingPaneContent.DESCRIPTION))
    }

    @Test
    fun `a live stream with related off shows the description under a closed chat entry`() {
        assertThat(resting(showRelatedVideos = false, commentsKeptOpen = true, liveChatAvailable = true, isLive = true))
            .isEqualTo(RestingSidePane(RestingPaneContent.DESCRIPTION, liveChatEntry = true))
    }

    @Test
    fun `a chat replay with related off keeps its comments under the entry`() {
        assertThat(resting(showRelatedVideos = false, commentsKeptOpen = true, liveChatAvailable = true))
            .isEqualTo(RestingSidePane(RestingPaneContent.COMMENTS, liveChatEntry = true))
    }

    private fun resting(
        liveChatAvailable: Boolean = false,
        liveChatOpen: Boolean = false,
        showRelatedVideos: Boolean = true,
        commentsEnabled: Boolean = true,
        commentsKeptOpen: Boolean = false,
        isLive: Boolean = false,
    ) = restingSidePane(liveChatAvailable, liveChatOpen, showRelatedVideos, commentsEnabled, commentsKeptOpen, isLive)
}
