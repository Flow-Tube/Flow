package io.github.aedev.flow.ui.components.musicplayer.controls

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SegmentPositionTest {
    @Test
    fun `a lone button is round on every side`() {
        assertThat(segmentPosition(0, 1)).isEqualTo(SegmentPosition.SINGLE)
    }

    @Test
    fun `the ends round off and the middle stays square`() {
        assertThat((0 until 5).map { segmentPosition(it, 5) })
            .containsExactly(
                SegmentPosition.LEADING,
                SegmentPosition.INNER,
                SegmentPosition.INNER,
                SegmentPosition.INNER,
                SegmentPosition.TRAILING,
            ).inOrder()
        assertThat((0 until 2).map { segmentPosition(it, 2) })
            .containsExactly(SegmentPosition.LEADING, SegmentPosition.TRAILING)
            .inOrder()
    }
}
