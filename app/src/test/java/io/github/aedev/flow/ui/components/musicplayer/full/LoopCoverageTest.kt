package io.github.aedev.flow.ui.components.musicplayer.full

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoopCoverageTest {
    @Test
    fun `a layer with no loop frame shows its still whole`() {
        assertThat(LoopCoverage().covered).isFalse()
    }

    @Test
    fun `the still stays covered while the next loop takes over from the outgoing one`() {
        val coverage = LoopCoverage()
        coverage.add()
        coverage.add()
        coverage.remove()
        assertThat(coverage.covered).isTrue()
        coverage.remove()
        assertThat(coverage.covered).isFalse()
    }
}
