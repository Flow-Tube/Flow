package io.github.aedev.flow.ui.components.videoplayer.gesture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoPlayerZoomSettleTest {
    @Test
    fun `a picture that may shrink rests below fit, down to half`() {
        assertThat(settleTarget(0.7f, fill = null, zoomOut = true)).isEqualTo(0.7f)
        assertThat(settleTarget(0.5f, fill = null, zoomOut = true)).isEqualTo(0.5f)
        assertThat(settleTarget(0.42f, fill = null, zoomOut = true)).isEqualTo(0.5f)
    }

    @Test
    fun `a release near fit lands exactly on it`() {
        assertThat(settleTarget(0.97f, fill = null, zoomOut = true)).isEqualTo(1f)
        assertThat(settleTarget(1.03f, fill = null, zoomOut = true)).isEqualTo(1f)
        assertThat(settleTarget(0.95f, fill = null, zoomOut = true)).isEqualTo(0.95f)
    }

    @Test
    fun `a picture that may not shrink springs back to fit as before`() {
        assertThat(settleTarget(0.7f, fill = null, zoomOut = false)).isEqualTo(1f)
        assertThat(settleTarget(1.01f, fill = null, zoomOut = false)).isEqualTo(1f)
        assertThat(settleTarget(1.03f, fill = null, zoomOut = false)).isEqualTo(1.03f)
    }

    @Test
    fun `the top bound and the fill lock hold either way`() {
        assertThat(settleTarget(7f, fill = null, zoomOut = true)).isEqualTo(6f)
        assertThat(settleTarget(7f, fill = null, zoomOut = false)).isEqualTo(6f)
        assertThat(settleTarget(1.27f, fill = 1.25f, zoomOut = true)).isEqualTo(1.25f)
        assertThat(settleTarget(1.27f, fill = 1.25f, zoomOut = false)).isEqualTo(1.25f)
    }

    @Test
    fun `fit locks only when the picture may shrink`() {
        assertThat(detentOf(0.98f, fill = null, fitSnaps = true)).isEqualTo(ZoomDetent.FIT)
        assertThat(detentOf(0.98f, fill = null, fitSnaps = false)).isEqualTo(ZoomDetent.NONE)
        assertThat(snapZoom(0.98f, fill = null, fitSnaps = true)).isEqualTo(1f)
        assertThat(snapZoom(0.9f, fill = null, fitSnaps = true)).isEqualTo(0.9f)
    }

    @Test
    fun `when fit and fill are both near, the nearer one wins`() {
        assertThat(detentOf(1.03f, fill = 1.05f, fitSnaps = true)).isEqualTo(ZoomDetent.FILL)
        assertThat(detentOf(1.01f, fill = 1.05f, fitSnaps = true)).isEqualTo(ZoomDetent.FIT)
        assertThat(detentOf(1.05f, fill = 1.05f, fitSnaps = true)).isEqualTo(ZoomDetent.FILL)
    }
}
