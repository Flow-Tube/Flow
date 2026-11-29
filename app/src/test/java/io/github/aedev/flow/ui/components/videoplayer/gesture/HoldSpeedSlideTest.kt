package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HoldSpeedSlideTest {
    private fun slide(
        start: Float = 2.0f,
        step: Float = 0.1f,
        isLive: Boolean = false,
        isRtl: Boolean = false,
    ) = HoldSpeedSlide(
        startSpeed = start,
        step = step,
        isLive = isLive,
        isRtl = isRtl,
        deadZonePx = 24f,
        stepTravelPx = 16f,
    )

    private fun x(dx: Float) = Offset(dx, 0f)

    @Test
    fun `a finger resting inside the dead zone keeps the hold speed`() {
        val slide = slide()
        assertThat(slide.moveTo(x(23f))).isNull()
        assertThat(slide.moveTo(x(-23f))).isNull()
        assertThat(slide.speed).isEqualTo(2.0f)
    }

    @Test
    fun `one step per step travel past the dead zone`() {
        val slide = slide()
        assertThat(slide.moveTo(x(39f))).isNull()
        assertThat(slide.moveTo(x(40f))).isEqualTo(2.1f)
        assertThat(slide.moveTo(x(56f))).isEqualTo(2.2f)
    }

    @Test
    fun `sliding left slows the hold`() {
        assertThat(slide().moveTo(x(-40f))).isEqualTo(1.9f)
    }

    @Test
    fun `the dead zone applies once, so coming back keeps stepping`() {
        val slide = slide()
        slide.moveTo(x(40f))
        assertThat(slide.moveTo(x(24f))).isEqualTo(2.0f)
        assertThat(slide.moveTo(x(8f))).isEqualTo(1.9f)
    }

    @Test
    fun `steps follow the chosen speed swipe step`() {
        assertThat(slide(step = 0.25f).moveTo(x(40f))).isEqualTo(2.25f)
    }

    @Test
    fun `right to left layouts mirror the direction`() {
        assertThat(slide(isRtl = true).moveTo(x(40f))).isEqualTo(1.9f)
        assertThat(slide(isRtl = true).moveTo(x(-40f))).isEqualTo(2.1f)
    }

    @Test
    fun `vertical travel is ignored`() {
        val slide = slide()
        assertThat(slide.moveTo(Offset(0f, 500f))).isNull()
        assertThat(slide.moveTo(Offset(10f, -300f))).isNull()
        assertThat(slide.speed).isEqualTo(2.0f)
    }

    @Test
    fun `the speed stops at 4x and turns back after one step`() {
        val slide = slide(start = 3.9f)
        assertThat(slide.moveTo(x(40f))).isEqualTo(4.0f)
        assertThat(slide.moveTo(x(400f))).isNull()
        assertThat(slide.moveTo(x(384f))).isEqualTo(3.9f)
    }

    @Test
    fun `the speed stops at 0_1x and turns back after one step`() {
        val slide = slide(start = 0.2f)
        assertThat(slide.moveTo(x(-40f))).isEqualTo(0.1f)
        assertThat(slide.moveTo(x(-400f))).isNull()
        assertThat(slide.moveTo(x(-384f))).isEqualTo(0.2f)
    }

    @Test
    fun `a live stream keeps its speed`() {
        val slide = slide(isLive = true)
        assertThat(slide.moveTo(x(400f))).isNull()
        assertThat(slide.moveTo(x(-400f))).isNull()
        assertThat(slide.speed).isEqualTo(2.0f)
    }
}
