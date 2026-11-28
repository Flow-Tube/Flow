package io.github.aedev.flow.ui.components.videoplayer.gesture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TwoFingerSpeedSwipeTest {
    private fun classify(
        available: Boolean = true,
        scale: Float = 1f,
        dx: Float = 0f,
        dy: Float = -40f,
        spanChange: Float = 0f,
    ) = isTwoFingerSpeedSwipe(available, scale, centroidDx = dx, centroidDy = dy, spanChange = spanChange)

    @Test
    fun `both fingers moving up together is a speed swipe`() {
        assertThat(classify()).isTrue()
        assertThat(classify(dy = 40f)).isTrue()
    }

    @Test
    fun `nothing is a speed swipe while the swipe is unavailable`() {
        assertThat(classify(available = false)).isFalse()
    }

    @Test
    fun `a zoomed video keeps two-finger drags for panning`() {
        assertThat(classify(scale = 1.5f)).isFalse()
        assertThat(classify(scale = ZOOM_RESET_THRESHOLD)).isTrue()
    }

    @Test
    fun `a sideways drag is not a speed swipe`() {
        assertThat(classify(dx = 50f, dy = 40f)).isFalse()
        assertThat(classify(dx = 40f, dy = 40f)).isFalse()
    }

    @Test
    fun `a pinch stays a pinch`() {
        assertThat(classify(dy = -10f, spanChange = 30f)).isFalse()
        assertThat(classify(dy = -40f, spanChange = -21f)).isFalse()
        assertThat(classify(dy = -40f, spanChange = 20f)).isTrue()
    }
}
