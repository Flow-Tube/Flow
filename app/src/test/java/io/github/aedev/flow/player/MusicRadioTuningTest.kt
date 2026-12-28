package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.pages.RadioFilter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicRadioTuningTest {
    private val all = RadioFilter("All", "mix", null, selected = true)
    private val popular = RadioFilter("Popular", "popular", "p")
    private val tuning = MusicRadioTuning().apply { offer(listOf(all, popular)) }

    private fun selected() =
        tuning.filters.value
            .filter { it.selected }
            .map { it.label }

    @Test
    fun `a pick reaches the service once, and picking it again asks nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val asked = mutableListOf<String>()
            backgroundScope.launch { tuning.picks.collect { asked += it.label } }

            tuning.pick(popular)
            tuning.pick(popular)

            assertThat(asked).containsExactly("Popular")
            assertThat(selected()).containsExactly("Popular")
        }

    @Test
    fun `a filter counts as playing only once its songs are in`() {
        tuning.pick(popular)
        assertThat(tuning.isTuned).isFalse()

        tuning.confirm(popular)
        assertThat(tuning.isTuned).isTrue()
    }

    @Test
    fun `a failed filter goes back to the one still playing`() {
        tuning.pick(popular)
        tuning.revert()

        assertThat(selected()).containsExactly("All")
        assertThat(tuning.isTuned).isFalse()
    }

    @Test
    fun `a new station drops the last one's filters, and a lone filter is no choice`() {
        tuning.pick(popular)
        tuning.confirm(popular)

        tuning.offer(listOf(all))

        assertThat(tuning.filters.value).isEmpty()
        assertThat(tuning.isTuned).isFalse()
    }
}
