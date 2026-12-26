package io.github.aedev.flow.ui.components.videoplayer.controls

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FullscreenActionPlacementTest {
    private fun place(
        rowEnabled: Boolean = true,
        isFullscreen: Boolean = true,
        isPortraitFullscreen: Boolean = false,
        commentsButtonEnabled: Boolean = true,
        isCommentsAvailable: Boolean = true,
        isLiveChatAvailable: Boolean = false,
        isChatPanelOpen: Boolean = false,
    ) = fullscreenActionPlacement(
        rowEnabled = rowEnabled,
        isFullscreen = isFullscreen,
        isPortraitFullscreen = isPortraitFullscreen,
        commentsButtonEnabled = commentsButtonEnabled,
        isCommentsAvailable = isCommentsAvailable,
        isLiveChatAvailable = isLiveChatAvailable,
        isChatPanelOpen = isChatPanelOpen,
    )

    @Test
    fun `with the row off the pill row and top bar keep today's buttons`() {
        val landscape = place(rowEnabled = false, isLiveChatAvailable = true)
        assertThat(landscape.showRow).isFalse()
        assertThat(landscape.rowShowsComments).isFalse()
        assertThat(landscape.rowShowsLiveChat).isFalse()
        assertThat(landscape.pillShowsComments).isTrue()
        assertThat(landscape.topBarShowsLiveChat).isTrue()

        val portrait = place(rowEnabled = false, isPortraitFullscreen = true, isLiveChatAvailable = true)
        assertThat(portrait.pillShowsComments).isFalse()
        assertThat(portrait.topBarShowsLiveChat).isTrue()
    }

    @Test
    fun `the row takes comments and live chat away from the pills and the top bar`() {
        val placement = place(isLiveChatAvailable = true)
        assertThat(placement.showRow).isTrue()
        assertThat(placement.rowShowsComments).isTrue()
        assertThat(placement.rowShowsLiveChat).isTrue()
        assertThat(placement.pillShowsComments).isFalse()
        assertThat(placement.topBarShowsLiveChat).isFalse()
    }

    @Test
    fun `the row shows in portrait fullscreen too`() {
        val placement = place(isPortraitFullscreen = true)
        assertThat(placement.showRow).isTrue()
        assertThat(placement.rowShowsComments).isTrue()
    }

    @Test
    fun `outside fullscreen nothing changes and no row shows`() {
        val placement = place(isFullscreen = false, isLiveChatAvailable = true)
        assertThat(placement.showRow).isFalse()
        assertThat(placement.rowShowsComments).isFalse()
        assertThat(placement.rowShowsLiveChat).isFalse()
        assertThat(placement.pillShowsComments).isFalse()
        assertThat(placement.topBarShowsLiveChat).isFalse()
    }

    @Test
    fun `comments need both the button setting and available comments`() {
        assertThat(place(commentsButtonEnabled = false).rowShowsComments).isFalse()
        assertThat(place(isCommentsAvailable = false).rowShowsComments).isFalse()
        assertThat(place(rowEnabled = false, commentsButtonEnabled = false).pillShowsComments).isFalse()
    }

    @Test
    fun `an open chat panel hides the row but keeps the buttons out of the pills`() {
        val placement = place(isLiveChatAvailable = true, isChatPanelOpen = true)
        assertThat(placement.showRow).isFalse()
        assertThat(placement.pillShowsComments).isFalse()
        assertThat(placement.topBarShowsLiveChat).isFalse()
    }
}
