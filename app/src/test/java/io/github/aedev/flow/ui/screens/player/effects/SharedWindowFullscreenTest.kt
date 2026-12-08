package io.github.aedev.flow.ui.screens.player.effects

import android.content.pm.ActivityInfo
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A split-screen or freeform window is sized by the person, so the player never turns it (#2652). */
class SharedWindowFullscreenTest {
    @Test
    fun `fullscreen asks for the video's orientation in a full window`() {
        assertThat(fullscreenOrientation(isPortrait = false, videoAspectRatio = 16f / 9f, windowShared = false))
            .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        assertThat(fullscreenOrientation(isPortrait = false, videoAspectRatio = 9f / 16f, windowShared = false))
            .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)
        assertThat(fullscreenOrientation(isPortrait = true, videoAspectRatio = 16f / 9f, windowShared = false))
            .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    @Test
    fun `fullscreen asks for no orientation in a shared window`() {
        listOf(true, false).forEach { portrait ->
            listOf(16f / 9f, 9f / 16f).forEach { ratio ->
                assertThat(fullscreenOrientation(portrait, ratio, windowShared = true))
                    .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
            }
        }
    }

    @Test
    fun `a compact landscape window opens fullscreen only when it is the whole screen`() {
        assertThat(landscape()).isTrue()
        assertThat(landscape(windowShared = true)).isFalse()
    }

    @Test
    fun `portrait, large, pip and collapsed players never open fullscreen on their own`() {
        assertThat(landscape(isLandscape = false)).isFalse()
        assertThat(landscape(isLargeWindow = true)).isFalse()
        assertThat(landscape(isInPipMode = true)).isFalse()
        assertThat(landscape(isExpanded = false)).isFalse()
    }

    private fun landscape(
        isLandscape: Boolean = true,
        isLargeWindow: Boolean = false,
        isInPipMode: Boolean = false,
        windowShared: Boolean = false,
        isExpanded: Boolean = true,
    ) = landscapeOpensFullscreen(isLandscape, isLargeWindow, isInPipMode, windowShared, isExpanded)
}
