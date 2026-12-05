package io.github.aedev.flow.ui.screens.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SubscriptionFeedPresenterTest {
    private val scope = CoroutineScope(SupervisorJob())
    private val uiState = MutableStateFlow(SubscriptionsUiState())

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `a length looked up stays on the lists a refresh hands over later`() =
        runTest {
            val feed = SubscriptionFeedPresenter(scope, uiState) { FeedExclusions.NONE }
            feed.show(listOf(video("a")))
            feed.applyLookups(mapOf("a" to video("a", duration = 754)))

            feed.show(listOf(video("a"), video("b")))

            val state = await { it.recentVideos.size == 2 }
            assertThat(state.recentVideos.first { it.id == "a" }.duration).isEqualTo(754)
        }

    @Test
    fun `the newest list wins over a render still running`() =
        runTest {
            val firstRender = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            val feed =
                SubscriptionFeedPresenter(scope, uiState) {
                    if (calls.getAndIncrement() == 0) firstRender.await()
                    FeedExclusions.NONE
                }
            feed.show(listOf(video("old")))
            withContext(Dispatchers.Default) { withTimeout(TIMEOUT_MS) { while (calls.get() == 0) Thread.yield() } }

            feed.show(listOf(video("new")))
            firstRender.complete(Unit)

            val state = await { it.recentVideos.singleOrNull()?.id == "new" }
            assertThat(state.recentVideos.single().id).isEqualTo("new")
            withContext(Dispatchers.Default) { withTimeout(TIMEOUT_MS) { while (calls.get() < 2) Thread.yield() } }
            assertThat(
                uiState.value.recentVideos
                    .single()
                    .id,
            ).isEqualTo("new")
        }

    @Test
    fun `a held upload shows only when asked for`() =
        runTest {
            val feed = SubscriptionFeedPresenter(scope, uiState) { FeedExclusions.NONE }
            feed.show(listOf(video("a")))
            await { it.recentVideos.size == 1 }

            feed.show(listOf(video("new"), video("a", duration = 754)), holdNew = true)

            val holding = await { it.hasHeldVideos }
            assertThat(holding.recentVideos.map { it.id to it.duration }).containsExactly("a" to 754)
            assertThat(feed.showHeld()).isTrue()
            val shown = await { !it.hasHeldVideos && it.recentVideos.size == 2 }
            assertThat(shown.recentVideos.map { it.id }).containsExactly("new", "a")
            assertThat(feed.showHeld()).isFalse()
        }

    private suspend fun await(predicate: (SubscriptionsUiState) -> Boolean): SubscriptionsUiState =
        withContext(Dispatchers.Default) { withTimeout(TIMEOUT_MS) { uiState.first(predicate) } }

    private fun video(
        id: String,
        duration: Int = 0,
    ) = Video(
        id = id,
        title = "Video $id",
        channelName = "Channel",
        channelId = "UCchannel",
        thumbnailUrl = "",
        duration = duration,
        viewCount = 0,
        uploadDate = "",
    )

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
