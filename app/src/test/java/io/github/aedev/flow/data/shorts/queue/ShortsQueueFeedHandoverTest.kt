package io.github.aedev.flow.data.shorts.queue

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ShortsQueueFeedHandoverTest {
    private fun factory(
        shortsShown: Boolean,
        continueSetting: Boolean,
    ): ShortsQueueLoaderFactory {
        val preferences =
            mockk<PlayerPreferences>(relaxed = true) {
                every { shortsContentEnabled } returns flowOf(shortsShown)
                every { shortsQueueContinuesIntoFeed } returns flowOf(continueSetting)
            }
        return ShortsQueueLoaderFactory(
            shortsRepository = mockk(relaxed = true),
            playlistRepository = mockk(relaxed = true),
            subscriptionFeedRepository = mockk(relaxed = true),
            subscriptionRepository = mockk(relaxed = true),
            subscriptionWatchedVideos = mockk(relaxed = true),
            playerPreferences = preferences,
            handoff = mockk(relaxed = true),
            neuroEngine = mockk(relaxed = true),
        )
    }

    @Test
    fun `a finished queue goes on into the feed while Shorts show`() =
        runTest {
            assertThat(factory(shortsShown = true, continueSetting = true).continuesIntoFeed()).isTrue()
        }

    @Test
    fun `a finished queue ends at its last Short while Shorts are hidden`() =
        runTest {
            assertThat(factory(shortsShown = false, continueSetting = true).continuesIntoFeed()).isFalse()
        }

    @Test
    fun `the continue setting still ends it while Shorts show`() =
        runTest {
            assertThat(factory(shortsShown = true, continueSetting = false).continuesIntoFeed()).isFalse()
        }
}
