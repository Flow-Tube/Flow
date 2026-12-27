package io.github.aedev.flow.ui.screens.player.state

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import org.junit.Test

class PlayerResizeModeTest {
    private fun mode(
        isFullscreen: Boolean = true,
        spherical: Boolean = false,
        override: Int? = null,
        startMode: Int = PlayerResizeMode.ZOOM,
        videoAspectRatio: Float = 16f / 9f,
        portraitLayout: Boolean = false,
        croppedByPanel: Boolean = false,
    ) = effectiveResizeMode(isFullscreen, spherical, override, startMode, videoAspectRatio, portraitLayout, croppedByPanel)

    @Test
    fun `the page player always fits, whatever the button or the setting say`() {
        assertThat(mode(isFullscreen = false)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(isFullscreen = false, override = PlayerResizeMode.ZOOM)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `the 360 view always fits`() {
        assertThat(mode(spherical = true)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(spherical = true, override = PlayerResizeMode.FILL)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `fullscreen fits with the setting off`() {
        assertThat(mode(startMode = PlayerResizeMode.FIT)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `the setting zooms a landscape video in landscape and a portrait video in portrait`() {
        assertThat(mode()).isEqualTo(PlayerResizeMode.ZOOM)
        assertThat(mode(videoAspectRatio = 9f / 16f, portraitLayout = true)).isEqualTo(PlayerResizeMode.ZOOM)
    }

    @Test
    fun `the setting leaves a video facing the other way fitted`() {
        assertThat(mode(portraitLayout = true)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(videoAspectRatio = 9f / 16f)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(videoAspectRatio = 1f)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(videoAspectRatio = 1f, portraitLayout = true)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `starting in fill follows the same rule as zoom`() {
        assertThat(mode(startMode = PlayerResizeMode.FILL)).isEqualTo(PlayerResizeMode.FILL)
        assertThat(mode(startMode = PlayerResizeMode.FILL, portraitLayout = true)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `every size maps to a resize mode and back`() {
        listOf(PlayerResizeMode.FIT, PlayerResizeMode.FILL, PlayerResizeMode.ZOOM).forEach {
            assertThat(pictureSizeOf(it).toResizeMode()).isEqualTo(it)
        }
    }

    @Test
    fun `the button's choice wins over the setting for the session`() {
        assertThat(mode(override = PlayerResizeMode.FIT)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(startMode = PlayerResizeMode.FIT, override = PlayerResizeMode.FILL)).isEqualTo(PlayerResizeMode.FILL)
        assertThat(mode(portraitLayout = true, override = PlayerResizeMode.ZOOM)).isEqualTo(PlayerResizeMode.ZOOM)
    }

    @Test
    fun `next cycles fit fill zoom`() {
        assertThat(PlayerResizeMode.next(PlayerResizeMode.FIT)).isEqualTo(PlayerResizeMode.FILL)
        assertThat(PlayerResizeMode.next(PlayerResizeMode.FILL)).isEqualTo(PlayerResizeMode.ZOOM)
        assertThat(PlayerResizeMode.next(PlayerResizeMode.ZOOM)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `a page player a panel holds short crops to fill`() {
        assertThat(mode(isFullscreen = false, croppedByPanel = true)).isEqualTo(PlayerResizeMode.ZOOM)
    }

    @Test
    fun `a panel never crops the 360 view or changes fullscreen`() {
        assertThat(mode(isFullscreen = false, spherical = true, croppedByPanel = true)).isEqualTo(PlayerResizeMode.FIT)
        assertThat(mode(startMode = PlayerResizeMode.FIT, croppedByPanel = true)).isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `releasing a pinch-out on the fill detent of a fitted picture zooms to fill`() {
        assertThat(pinchResizeTarget(PlayerResizeMode.FIT, scale = 1f, spanRatio = 1.3f, inFillDetent = true))
            .isEqualTo(PlayerResizeMode.ZOOM)
        assertThat(pinchResizeTarget(PlayerResizeMode.FIT, scale = 1f, spanRatio = 1.6f, inFillDetent = false)).isNull()
    }

    @Test
    fun `a pinch-in at rest on a zoomed or stretched picture goes back to fit`() {
        assertThat(pinchResizeTarget(PlayerResizeMode.ZOOM, scale = 1f, spanRatio = 0.8f, inFillDetent = false))
            .isEqualTo(PlayerResizeMode.FIT)
        assertThat(pinchResizeTarget(PlayerResizeMode.FILL, scale = 1f, spanRatio = 0.8f, inFillDetent = false))
            .isEqualTo(PlayerResizeMode.FIT)
    }

    @Test
    fun `a pinch-in that has not closed past the threshold changes nothing`() {
        assertThat(pinchResizeTarget(PlayerResizeMode.ZOOM, scale = 1f, spanRatio = 0.9f, inFillDetent = false)).isNull()
        assertThat(pinchResizeTarget(PlayerResizeMode.ZOOM, scale = 1f, spanRatio = PINCH_TO_FIT_SPAN, inFillDetent = false)).isNull()
    }

    @Test
    fun `a pinch-in on a fitted picture is only a zoom`() {
        assertThat(pinchResizeTarget(PlayerResizeMode.FIT, scale = 1f, spanRatio = 0.5f, inFillDetent = false)).isNull()
    }

    @Test
    fun `a pinch-in from further zoomed in only zooms out`() {
        assertThat(pinchResizeTarget(PlayerResizeMode.ZOOM, scale = 2f, spanRatio = 0.5f, inFillDetent = false)).isNull()
        assertThat(pinchResizeTarget(PlayerResizeMode.FILL, scale = 1.5f, spanRatio = 0.5f, inFillDetent = false)).isNull()
    }

    @Test
    fun `each mode is named by its own label`() {
        assertThat(resizeModeLabel(PlayerResizeMode.FIT)).isEqualTo(R.string.resize_fit)
        assertThat(resizeModeLabel(PlayerResizeMode.FILL)).isEqualTo(R.string.resize_fill)
        assertThat(resizeModeLabel(PlayerResizeMode.ZOOM)).isEqualTo(R.string.resize_zoom)
    }
}
