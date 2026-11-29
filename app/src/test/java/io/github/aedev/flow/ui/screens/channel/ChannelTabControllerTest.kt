package io.github.aedev.flow.ui.screens.channel

import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.HiddenContent
import io.github.aedev.flow.data.local.WatchState
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.paging.WatchedIds
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.channel.ChannelFilterGroup
import io.github.aedev.flow.innertube.pages.channel.ChannelFilterOption
import io.github.aedev.flow.innertube.pages.channel.ChannelTabContent
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ChannelTabControllerTest {
    private val owner = FeedItemOwner(id = "UC1")

    @Before
    fun setUp() {
        mockkObject(YouTube)
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `the landing response fills the Home tab without a request of its own`() =
        runTest(UnconfinedTestDispatcher()) {
            val controller = ChannelTabController(backgroundScope, MutableStateFlow(HiddenContent()), MutableStateFlow(WatchedIds()))
            controller.reset("UC1", owner)

            controller.seedSections(ChannelTabKind.Home, ChannelTabContent(kind = ChannelTabKind.Home, owner = owner))
            controller.ensureLoaded(ChannelTabKind.Home, "EghmZWF0dXJlZPIG")

            assertThat(controller.states.value[ChannelTabKind.Home]?.loaded).isTrue()
            coVerify(exactly = 0) { YouTube.channelTab(any(), any(), any(), any()) }
        }

    // The load runs on the real network pool, so the test waits in real time for the first request
    // to arrive and gives a duplicate the same window to show up before counting.
    @Test
    fun `asking for the Home tab again while it loads sends one request`() =
        runBlocking {
            val calls = AtomicInteger()
            val firstCall = CompletableDeferred<Unit>()
            val answer = CompletableDeferred<Result<ChannelTabContent>>()
            coEvery { YouTube.channelTab(any(), any(), any(), any()) } coAnswers {
                calls.incrementAndGet()
                firstCall.complete(Unit)
                answer.await()
            }
            val scope = CoroutineScope(SupervisorJob())
            val controller = ChannelTabController(scope, MutableStateFlow(HiddenContent()), MutableStateFlow(WatchedIds()))
            controller.reset("UC1", owner)

            controller.ensureLoaded(ChannelTabKind.Home, "EghmZWF0dXJlZPIG")
            controller.ensureLoaded(ChannelTabKind.Home, "EghmZWF0dXJlZPIG")

            withTimeout(5_000) { firstCall.await() }
            delay(300)
            assertThat(calls.get()).isEqualTo(1)
            answer.complete(Result.success(ChannelTabContent(kind = ChannelTabKind.Home, owner = owner)))
            scope.cancel()
        }

    private fun video(id: String) =
        FeedItem.VideoItem(
            Video(
                id = id,
                title = id,
                channelName = "c",
                channelId = "UC1",
                thumbnailUrl = "",
                duration = 60,
                viewCount = 1,
                uploadDate = "",
            ),
        )

    private class Presenter : PagingDataPresenter<FeedItem>(mainContext = Dispatchers.Unconfined) {
        override suspend fun presentPagingDataEvent(event: PagingDataEvent<FeedItem>) = Unit

        fun ids(): List<String> = snapshot().items.map { (it as FeedItem.VideoItem).video.id }
    }

    private suspend fun Presenter.awaitIds(vararg ids: String) =
        withTimeout(5_000) {
            while (ids() != ids.toList()) delay(20)
        }

    // Pages load on the real network pool, so the test waits in real time for each list to settle.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the watched filter survives a sort change and drops a video watched since`() =
        runBlocking {
            val sort =
                ChannelFilterGroup(
                    title = null,
                    isDropdown = true,
                    options = listOf(ChannelFilterOption("Latest", selected = true), ChannelFilterOption("Popular", continuation = "pop")),
                )
            coEvery { YouTube.channelTab("UC1", "videos", any(), ChannelTabKind.Videos) } returns
                Result.success(
                    ChannelTabContent(kind = ChannelTabKind.Videos, items = listOf(video("v1"), video("v2")), filters = listOf(sort)),
                )
            coEvery { YouTube.channelTabContinuation("pop", any(), ChannelTabKind.Videos) } returns
                Result.success(
                    ChannelTabContent(kind = ChannelTabKind.Videos, items = listOf(video("v3"), video("v4")), filters = listOf(sort)),
                )
            val watched = MutableStateFlow(WatchedIds(asVideo = setOf("v1", "v3")))
            val scope = CoroutineScope(SupervisorJob())
            val controller = ChannelTabController(scope, MutableStateFlow(HiddenContent()), watched)
            val presenter = Presenter()
            scope.launch {
                controller.states
                    .map { it[ChannelTabKind.Videos]?.items }
                    .filterNotNull()
                    .flatMapLatest { it }
                    .collectLatest { presenter.collectFrom(it) }
            }

            controller.reset("UC1", owner, WatchState.UNWATCHED)
            controller.ensureLoaded(ChannelTabKind.Videos, "videos")
            presenter.awaitIds("v2")

            controller.selectFilter(ChannelTabKind.Videos, "videos", groupIndex = 0, optionIndex = 1)
            presenter.awaitIds("v4")
            assertThat(controller.watchState.value).isEqualTo(WatchState.UNWATCHED)

            watched.value = WatchedIds(asVideo = setOf("v1", "v3", "v4"))
            presenter.awaitIds()

            controller.setWatchState(WatchState.ANY)
            presenter.awaitIds("v3", "v4")
            assertThat(controller.states.value[ChannelTabKind.Videos]?.selected).containsExactly(1)
            coVerify(exactly = 1) { YouTube.channelTab(any(), any(), any(), any()) }
            scope.cancel()
        }
}
