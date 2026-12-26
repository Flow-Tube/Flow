package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerControlInsetsTest {
    @Test
    fun `without a cutout every layout keeps its own inset`() {
        assertThat(playerBottomControlsSidePadding(isFullscreen = false, isPortraitFullscreen = false, cutoutSide = 0.dp)).isEqualTo(12.dp)
        assertThat(playerBottomControlsSidePadding(isFullscreen = true, isPortraitFullscreen = true, cutoutSide = 0.dp)).isEqualTo(16.dp)
        assertThat(playerBottomControlsSidePadding(isFullscreen = true, isPortraitFullscreen = false, cutoutSide = 0.dp)).isEqualTo(56.dp)
        assertThat(playerSeekbarBottomPadding(isFullscreen = false, isPortraitFullscreen = false, cutoutBottom = 0.dp)).isEqualTo(0.dp)
        assertThat(playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = true, cutoutBottom = 0.dp)).isEqualTo(12.dp)
        assertThat(playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = false, cutoutBottom = 0.dp)).isEqualTo(30.dp)
    }

    @Test
    fun `a side cutout pushes the controls in, in portrait too`() {
        assertThat(playerBottomControlsSidePadding(isFullscreen = false, isPortraitFullscreen = false, cutoutSide = 40.dp)).isEqualTo(40.dp)
        assertThat(playerBottomControlsSidePadding(isFullscreen = true, isPortraitFullscreen = true, cutoutSide = 40.dp)).isEqualTo(40.dp)
        assertThat(playerBottomControlsSidePadding(isFullscreen = true, isPortraitFullscreen = false, cutoutSide = 40.dp)).isEqualTo(56.dp)
    }

    @Test
    fun `a bottom cutout lifts the fullscreen seek bar`() {
        assertThat(playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = true, cutoutBottom = 48.dp)).isEqualTo(48.dp)
        assertThat(playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = false, cutoutBottom = 48.dp)).isEqualTo(48.dp)
        assertThat(playerSeekbarBottomPadding(isFullscreen = false, isPortraitFullscreen = false, cutoutBottom = 48.dp)).isEqualTo(0.dp)
    }

    @Test
    fun `the fullscreen action row sits 12 dp off the bottom in both orientations`() {
        assertThat(
            playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = false, cutoutBottom = 0.dp, hasActionRow = true),
        ).isEqualTo(12.dp)
        assertThat(
            playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = true, cutoutBottom = 0.dp, hasActionRow = true),
        ).isEqualTo(12.dp)
        assertThat(
            playerSeekbarBottomPadding(isFullscreen = true, isPortraitFullscreen = false, cutoutBottom = 48.dp, hasActionRow = true),
        ).isEqualTo(48.dp)
        assertThat(
            playerSeekbarBottomPadding(isFullscreen = false, isPortraitFullscreen = false, cutoutBottom = 0.dp, hasActionRow = true),
        ).isEqualTo(0.dp)
    }
}
