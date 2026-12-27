package io.github.aedev.flow.player.crossfade

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TailStartStepsTest {
    @Test
    fun `steps read in the order they came, after the press`() {
        val steps = TailStartSteps().apply { start(nowMs = 10_000L) }
        steps.mark("loaded", 10_090L)
        steps.mark("ready", 10_380L)
        steps.mark("track", 10_417L)

        assertThat(steps.summary()).isEqualTo("loaded=90ms ready=380ms track=417ms")
    }

    @Test
    fun `only the first time of a step counts`() {
        val steps = TailStartSteps().apply { start(nowMs = 0L) }
        steps.mark("loaded", 90L)
        steps.mark("loaded", 400L)

        assertThat(steps.summary()).isEqualTo("loaded=90ms")
    }

    @Test
    fun `a new seek starts a clean list`() {
        val steps = TailStartSteps().apply { start(nowMs = 0L) }
        steps.mark("ready", 300L)
        steps.start(nowMs = 5_000L)
        steps.mark("ready", 5_120L)

        assertThat(steps.summary()).isEqualTo("ready=120ms")
    }
}
