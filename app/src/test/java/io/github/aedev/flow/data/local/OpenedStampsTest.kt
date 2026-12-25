package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class OpenedStampsTest {
    @Test
    fun `an open does not count as a watch, and a second open keeps the first time`() =
        runTest {
            val stamps = OpenedStamps()

            stamps.opening("v") { 100L }
            stamps.opening("v") { 999L }

            assertThat(stamps.playedAtMs("v", recordAtMs = 999L)).isEqualTo(100L)
        }

    @Test
    fun `a video Flow never had stays unplayed while it opens`() =
        runTest {
            val stamps = OpenedStamps()

            stamps.opening("new") { null }

            assertThat(stamps.playedAtMs("new", recordAtMs = 999L)).isNull()
        }

    @Test
    fun `progress saved by Flow, or another video opened, makes the row tell again`() =
        runTest {
            val stamps = OpenedStamps()
            stamps.opening("v") { 100L }

            stamps.played("v")
            assertThat(stamps.playedAtMs("v", recordAtMs = 500L)).isEqualTo(500L)

            stamps.opening("v") { 500L }
            stamps.opening("other") { 7L }
            assertThat(stamps.playedAtMs("v", recordAtMs = 900L)).isEqualTo(900L)
        }
}
