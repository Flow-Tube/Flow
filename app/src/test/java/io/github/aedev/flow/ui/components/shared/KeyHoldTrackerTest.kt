package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KeyHoldTrackerTest {
    private val space = 62
    private val k = 39

    @Test
    fun `a tap toggles when the key comes up`() {
        val tracker = KeyHoldTracker()

        assertThat(tracker.onDown(space, repeat = false)).isEqualTo(KeyHoldStep.NONE)
        assertThat(tracker.onUp(space)).isEqualTo(KeyHoldStep.TOGGLE)
    }

    @Test
    fun `the first repeat starts the hold once and the release ends it without a toggle`() {
        val tracker = KeyHoldTracker()
        tracker.onDown(space, repeat = false)

        assertThat(tracker.onDown(space, repeat = true)).isEqualTo(KeyHoldStep.START_HOLD)
        tracker.holdStarted(true)
        assertThat(tracker.onDown(space, repeat = true)).isEqualTo(KeyHoldStep.NONE)
        assertThat(tracker.onUp(space)).isEqualTo(KeyHoldStep.END_HOLD)
        assertThat(tracker.holding).isFalse()
    }

    @Test
    fun `a hold that could not start neither toggles nor ends anything`() {
        val tracker = KeyHoldTracker()
        tracker.onDown(k, repeat = false)
        tracker.onDown(k, repeat = true)
        tracker.holdStarted(false)

        assertThat(tracker.onUp(k)).isEqualTo(KeyHoldStep.NONE)
    }

    @Test
    fun `a release whose press began elsewhere is not handled`() {
        val tracker = KeyHoldTracker()

        assertThat(tracker.onUp(space)).isNull()
        tracker.onDown(k, repeat = false)
        assertThat(tracker.onUp(space)).isNull()
    }

    @Test
    fun `cancelling a running hold reports it so the speed can be restored`() {
        val tracker = KeyHoldTracker()
        tracker.onDown(space, repeat = false)
        tracker.onDown(space, repeat = true)
        tracker.holdStarted(true)

        assertThat(tracker.cancel()).isTrue()
        assertThat(tracker.onUp(space)).isNull()
        assertThat(tracker.cancel()).isFalse()
    }
}
