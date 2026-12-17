package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Traces of two fingers, replayed frame by frame the way the gesture reads them, at a 20 px touch slop. */
class TwoFingerMoveTest {
    private val slop = 20f

    /** The first answer that is not Undecided as both fingers walk from their starts to their ends in [steps]. */
    private fun replay(
        start1: Offset,
        start2: Offset,
        end1: Offset,
        end2: Offset,
        steps: Int = 30,
    ): TwoFingerMove {
        val startSpan = (start1 - start2).getDistance()
        for (step in 1..steps) {
            val t = step / steps.toFloat()
            val now1 = start1 + (end1 - start1) * t
            val now2 = start2 + (end2 - start2) * t
            val spanChange = (now1 - now2).getDistance() - startSpan
            val move = classifyTwoFinger(now1 - start1, now2 - start2, spanChange, slop)
            if (move != TwoFingerMove.Undecided) return move
        }
        return TwoFingerMove.Undecided
    }

    private val left = Offset(400f, 500f)
    private val right = Offset(600f, 500f)

    @Test
    fun `fingers side by side moving up or down together are a speed swipe`() {
        assertThat(replay(left, right, left + Offset(0f, -120f), right + Offset(0f, -120f))).isEqualTo(TwoFingerMove.SpeedSwipe)
        assertThat(replay(left, right, left + Offset(0f, 120f), right + Offset(0f, 120f))).isEqualTo(TwoFingerMove.SpeedSwipe)
    }

    @Test
    fun `fingers fanning out a little during a swipe stay a speed swipe`() {
        assertThat(
            replay(left, right, left + Offset(-26f, -120f), right + Offset(26f, -120f)),
        ).isEqualTo(TwoFingerMove.SpeedSwipe)
        assertThat(
            replay(left, right, left + Offset(-30f, -90f), right + Offset(30f, -90f), steps = 6),
        ).isEqualTo(TwoFingerMove.SpeedSwipe)
    }

    @Test
    fun `one finger leading the other during a swipe stays a speed swipe`() {
        assertThat(replay(left, right, left + Offset(0f, -150f), right + Offset(0f, -118f))).isEqualTo(TwoFingerMove.SpeedSwipe)
    }

    @Test
    fun `stacked fingers moving up together are a speed swipe`() {
        val top = Offset(500f, 400f)
        val bottom = Offset(500f, 560f)
        assertThat(replay(top, bottom, top + Offset(0f, -140f), bottom + Offset(0f, -110f))).isEqualTo(TwoFingerMove.SpeedSwipe)
    }

    @Test
    fun `a plain pinch out or in is a pinch`() {
        assertThat(replay(left, right, left + Offset(-80f, 0f), right + Offset(80f, 0f))).isEqualTo(TwoFingerMove.Pinch)
        assertThat(replay(left, right, left + Offset(60f, 0f), right + Offset(-60f, 0f))).isEqualTo(TwoFingerMove.Pinch)
    }

    @Test
    fun `a pinch with one finger held still is a pinch`() {
        assertThat(replay(left, right, left, right + Offset(140f, 0f))).isEqualTo(TwoFingerMove.Pinch)
        val top = Offset(500f, 400f)
        val bottom = Offset(500f, 560f)
        assertThat(replay(top, bottom, top, bottom + Offset(0f, 140f))).isEqualTo(TwoFingerMove.Pinch)
    }

    @Test
    fun `a diagonal pinch is a pinch`() {
        val a = Offset(400f, 400f)
        val b = Offset(600f, 600f)
        assertThat(replay(a, b, a + Offset(-60f, -60f), b + Offset(60f, 60f))).isEqualTo(TwoFingerMove.Pinch)
    }

    @Test
    fun `a pinch drifting upwards is still a pinch`() {
        val top = Offset(500f, 400f)
        val bottom = Offset(500f, 560f)
        assertThat(replay(top, bottom, top + Offset(0f, -150f), bottom + Offset(0f, -10f))).isEqualTo(TwoFingerMove.Pinch)
    }

    @Test
    fun `a sideways two-finger drag is a pan, not a speed swipe`() {
        assertThat(replay(left, right, left + Offset(120f, -30f), right + Offset(120f, -30f))).isEqualTo(TwoFingerMove.Pinch)
    }

    @Test
    fun `fingers that barely move decide nothing`() {
        assertThat(replay(left, right, left + Offset(-8f, -12f), right + Offset(9f, -6f))).isEqualTo(TwoFingerMove.Undecided)
    }

    @Test
    fun `with the swipe off or the picture zoomed in, any movement is a pinch or pan`() {
        val up = Offset(0f, -60f)
        assertThat(twoFingerMove(true, swipeOn = false, scale = 1f, up, up, 0f, slop)).isEqualTo(TwoFingerMove.Pinch)
        assertThat(twoFingerMove(true, swipeOn = true, scale = 1.5f, up, up, 0f, slop)).isEqualTo(TwoFingerMove.Pinch)
        assertThat(twoFingerMove(true, swipeOn = true, scale = ZOOM_RESET_THRESHOLD, up, up, 0f, slop)).isEqualTo(TwoFingerMove.SpeedSwipe)
        assertThat(twoFingerMove(false, swipeOn = true, scale = 1f, up, up, 0f, slop)).isEqualTo(TwoFingerMove.Undecided)
    }
}
