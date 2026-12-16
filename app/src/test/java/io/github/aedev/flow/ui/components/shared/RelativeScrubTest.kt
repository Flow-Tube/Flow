package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RelativeScrubTest {
    private val track = 1_000f

    private fun scrub(
        start: Float = 0.5f,
        anchor: Float = 900f,
    ) = RelativeScrub(startFraction = start, anchorX = anchor, cancelAwayPx = 50f, cancelBackPx = 40f)

    @Test
    fun `the thumb starts at the playhead wherever the finger lands`() {
        assertThat(scrub(start = 0.2f, anchor = 900f).fractionAt(900f, track, 0L)).isWithin(1e-6f).of(0.2f)
    }

    @Test
    fun `the thumb moves by the finger's travel`() {
        val drag = scrub(start = 0.2f, anchor = 900f)
        assertThat(drag.fractionAt(1_000f, track, 0L)).isWithin(1e-6f).of(0.3f)
        assertThat(drag.fractionAt(800f, track, 0L)).isWithin(1e-6f).of(0.1f)
    }

    @Test
    fun `past the end the anchor follows, so turning back moves at once`() {
        val drag = scrub(start = 0.9f, anchor = 100f)
        assertThat(drag.fractionAt(400f, track, 0L)).isEqualTo(1f)
        assertThat(drag.fractionAt(390f, track, 0L)).isWithin(1e-6f).of(0.99f)
    }

    @Test
    fun `past the start the anchor follows too`() {
        val drag = scrub(start = 0.05f, anchor = 500f)
        assertThat(drag.fractionAt(200f, track, 0L)).isEqualTo(0f)
        assertThat(drag.fractionAt(210f, track, 0L)).isWithin(1e-6f).of(0.01f)
    }

    @Test
    fun `a track with no width keeps the thumb where it is`() {
        assertThat(scrub(start = 0.4f).fractionAt(10f, 0f, 0L)).isEqualTo(0.4f)
    }

    @Test
    fun `coming back near the start after going away offers to cancel`() {
        val drag = scrub(start = 0.5f, anchor = 500f)
        drag.fractionAt(600f, track, 0L)
        assertThat(drag.cancelArmed).isFalse()
        drag.fractionAt(520f, track, 100L)
        assertThat(drag.cancelArmed).isTrue()
        assertThat(drag.cancelsAt(500L)).isTrue()
    }

    @Test
    fun `a short wiggle never offers to cancel`() {
        val drag = scrub(start = 0.5f, anchor = 500f)
        drag.fractionAt(530f, track, 0L)
        drag.fractionAt(500f, track, 10L)
        assertThat(drag.cancelArmed).isFalse()
    }

    @Test
    fun `the offer lapses after its window and on moving away`() {
        val lapsed = scrub(start = 0.5f, anchor = 500f)
        lapsed.fractionAt(600f, track, 0L)
        lapsed.fractionAt(510f, track, 100L)
        assertThat(lapsed.cancelsAt(100L + RelativeScrub.CANCEL_WINDOW_MS + 1)).isFalse()
        lapsed.fractionAt(505f, track, 100L + RelativeScrub.CANCEL_WINDOW_MS + 1)
        assertThat(lapsed.cancelArmed).isFalse()

        val movedOn = scrub(start = 0.5f, anchor = 500f)
        movedOn.fractionAt(600f, track, 0L)
        movedOn.fractionAt(510f, track, 100L)
        movedOn.fractionAt(560f, track, 200L)
        assertThat(movedOn.cancelArmed).isFalse()
    }

    @Test
    fun `sideways travel past the slop starts a drag, vertical travel leaves the bar`() {
        assertThat(RelativeScrub.startsDrag(dx = 12f, dy = 3f, slopPx = 10f)).isTrue()
        assertThat(RelativeScrub.startsDrag(dx = 8f, dy = 0f, slopPx = 10f)).isFalse()
        assertThat(RelativeScrub.startsDrag(dx = 12f, dy = 20f, slopPx = 10f)).isFalse()
        assertThat(RelativeScrub.leavesBar(dx = 3f, dy = 12f, slopPx = 10f)).isTrue()
        assertThat(RelativeScrub.leavesBar(dx = 12f, dy = 11f, slopPx = 10f)).isFalse()
    }
}
