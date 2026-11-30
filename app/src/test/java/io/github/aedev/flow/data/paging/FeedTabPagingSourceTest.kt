package io.github.aedev.flow.data.paging

import androidx.paging.PagingSource
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.WatchState
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.model.Playlist
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.channel.ChannelTabContent
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FeedTabPagingSourceTest {
    private fun video(id: String) =
        FeedItem.VideoItem(
            Video(
                id = id,
                title = id,
                channelName = "c",
                channelId = "UCc",
                thumbnailUrl = "",
                duration = 60,
                viewCount = 1,
                uploadDate = "",
                timestamp = 0L,
            ),
        )

    private fun short(id: String) =
        FeedItem.ShortItem(
            Video(
                id = id,
                title = id,
                channelName = "c",
                channelId = "UCc",
                thumbnailUrl = "",
                duration = 0,
                viewCount = 1,
                uploadDate = "",
                isShort = true,
            ),
        )

    private fun playlist(id: String) = FeedItem.PlaylistItem(Playlist(id = id, name = id, thumbnailUrl = "", videoCount = 3))

    private class PageScript(
        private val pages: Map<String?, ChannelTabContent>,
    ) {
        val requested = mutableListOf<String?>()

        val loader =
            FeedTabPageLoader { continuation, _ ->
                requested += continuation
                pages[continuation]?.let { Result.success(it) } ?: Result.failure(IllegalStateException("no page $continuation"))
            }
    }

    /** Pages t0 (first), t1, t2... each naming the next and holding [perPage] fresh video ids. */
    private fun chain(
        pages: Int,
        perPage: Int,
    ): PageScript =
        PageScript(
            (0 until pages).associate { index ->
                val key = if (index == 0) null else "t$index"
                key to
                    ChannelTabContent(
                        kind = ChannelTabKind.Videos,
                        items = (0 until perPage).map { video("p${index}_$it") },
                        continuation = "t${index + 1}",
                    )
            },
        )

    private fun page(
        continuation: String?,
        vararg ids: String,
    ) = ChannelTabContent(kind = ChannelTabKind.Videos, items = ids.map(::video), continuation = continuation)

    private fun source(
        script: PageScript,
        sortToken: String? = null,
        watchState: WatchState = WatchState.ANY,
        watched: (Video) -> Boolean = { false },
    ) = FeedTabPagingSource(
        browseId = "UCc",
        params = "videos",
        kind = ChannelTabKind.Videos,
        sortToken = sortToken,
        loadPage = script.loader,
        loadContext = Dispatchers.Unconfined,
        watchState = watchState,
        watchedVideos = { videos -> videos.filter(watched).mapTo(HashSet()) { it.id } },
    )

    private suspend fun FeedTabPagingSource.loadPage(key: String? = null): PagingSource.LoadResult.Page<String, FeedItem> {
        val params =
            if (key == null) {
                PagingSource.LoadParams.Refresh<String>(null, 20, false)
            } else {
                PagingSource.LoadParams.Append(key, 20, false)
            }
        return load(params) as PagingSource.LoadResult.Page
    }

    @Test
    fun `hands the next token back as the key`() =
        runTest {
            val script = PageScript(mapOf(null to page("t1", "a"), "t1" to page("t2", "b")))
            val paging = source(script)

            val first = paging.loadPage()
            val second = paging.loadPage(first.nextKey)

            assertThat(first.nextKey).isEqualTo("t1")
            assertThat(second.nextKey).isEqualTo("t2")
            assertThat(second.data).containsExactly(video("b"))
        }

    @Test
    fun `a page that hands back its own token ends the list`() =
        runTest {
            val script = PageScript(mapOf(null to page("t1", "a"), "t1" to page("t1", "b")))
            val paging = source(script)

            val second = paging.loadPage(paging.loadPage().nextKey)

            assertThat(second.data).containsExactly(video("b"))
            assertThat(second.nextKey).isNull()
        }

    @Test
    fun `a sort chip page that names its own token ends the list`() =
        runTest {
            val script = PageScript(mapOf("chip" to page("chip", "a")))

            val first = source(script, sortToken = "chip").loadPage()

            assertThat(script.requested).containsExactly("chip")
            assertThat(first.nextKey).isNull()
        }

    @Test
    fun `two pages in a row with nothing new end the list`() =
        runTest {
            val script =
                PageScript(
                    mapOf(
                        null to page("t1", "a"),
                        "t1" to page("t2", "a"),
                        "t2" to page("t3"),
                    ),
                )
            val paging = source(script)

            val first = paging.loadPage()
            val second = paging.loadPage(first.nextKey)
            val third = paging.loadPage(second.nextKey)

            assertThat(second.data).isEmpty()
            assertThat(second.nextKey).isEqualTo("t2")
            assertThat(third.nextKey).isNull()
        }

    @Test
    fun `an empty page between full ones keeps the list going`() =
        runTest {
            val script =
                PageScript(
                    mapOf(
                        null to page("t1", "a"),
                        "t1" to page("t2"),
                        "t2" to page("t3", "b"),
                        "t3" to page("t4"),
                    ),
                )
            val paging = source(script)

            var key: String? = null
            repeat(4) { key = paging.loadPage(key).nextKey }

            assertThat(key).isEqualTo("t4")
        }

    @Test
    fun `without a watch filter a load is one request and keeps every item`() =
        runTest {
            val script = chain(pages = 3, perPage = 2)

            val first = source(script, watched = { true }).loadPage()

            assertThat(script.requested).containsExactly(null)
            assertThat(first.data).containsExactly(video("p0_0"), video("p0_1")).inOrder()
            assertThat(first.nextKey).isEqualTo("t1")
        }

    @Test
    fun `Unwatched reads on until a load holds six items`() =
        runTest {
            val script = chain(pages = 4, perPage = 5)
            val watched = setOf("p0_0", "p0_1", "p1_0", "p1_1")

            val first = source(script, watchState = WatchState.UNWATCHED, watched = { it.id in watched }).loadPage()

            assertThat(script.requested).containsExactly(null, "t1").inOrder()
            assertThat(first.data.map { (it as FeedItem.VideoItem).video.id })
                .containsExactly("p0_2", "p0_3", "p0_4", "p1_2", "p1_3", "p1_4")
                .inOrder()
            assertThat(first.nextKey).isEqualTo("t2")
        }

    @Test
    fun `Watched keeps only watched videos`() =
        runTest {
            val script = chain(pages = 1, perPage = 3)

            val first = source(script, watchState = WatchState.WATCHED, watched = { it.id == "p0_1" }).loadPage()

            assertThat(first.data).containsExactly(video("p0_1"))
        }

    @Test
    fun `a thinned load stops at three requests`() =
        runTest {
            val script = chain(pages = 6, perPage = 4)

            val first = source(script, watchState = WatchState.UNWATCHED, watched = { true }).loadPage()

            assertThat(script.requested).containsExactly(null, "t1", "t2").inOrder()
            assertThat(first.data).isEmpty()
            assertThat(first.nextKey).isEqualTo("t3")
        }

    @Test
    fun `a watch filter that keeps finding nothing ends the list after two loads`() =
        runTest {
            val script = chain(pages = 8, perPage = 4)
            val paging = source(script, watchState = WatchState.UNWATCHED, watched = { true })

            val first = paging.loadPage()
            val second = paging.loadPage(first.nextKey)

            assertThat(first.nextKey).isNotNull()
            assertThat(second.nextKey).isNull()
            assertThat(script.requested).hasSize(6)
        }

    @Test
    fun `a thinned load stops reading on when a page repeats its token`() =
        runTest {
            val script = PageScript(mapOf(null to page("t1", "a"), "t1" to page("t1", "b")))

            val first = source(script, watchState = WatchState.UNWATCHED, watched = { false }).loadPage()

            assertThat(script.requested).containsExactly(null, "t1").inOrder()
            assertThat(first.data).containsExactly(video("a"), video("b")).inOrder()
            assertThat(first.nextKey).isNull()
        }

    @Test
    fun `a refill that fails keeps what it kept and resumes from the failed page`() =
        runTest {
            val script = PageScript(mapOf(null to page("t1", "a", "b")))

            val first = source(script, watchState = WatchState.UNWATCHED).loadPage()

            assertThat(first.data).containsExactly(video("a"), video("b")).inOrder()
            assertThat(first.nextKey).isEqualTo("t1")
        }

    @Test
    fun `a Short is watched on the Shorts line, a video on the user's threshold`() =
        runTest {
            val history = listOf(WatchProgress("s", 55_000, 60_000, timestamp = 1L), WatchProgress("v", 55_000, 60_000, timestamp = 1L))
            val ids = WatchedIds.of(history, WatchedThreshold.PERCENT_99, countImported = false)
            val script =
                PageScript(mapOf(null to ChannelTabContent(kind = ChannelTabKind.Shorts, items = listOf(short("s"), video("v")))))

            val first = source(script, watchState = WatchState.UNWATCHED, watched = ids::isWatched).loadPage()

            assertThat(first.data).containsExactly(video("v"))
        }

    @Test
    fun `items without a watched state pass either filter untouched`() =
        runTest {
            fun script() =
                PageScript(
                    mapOf(null to ChannelTabContent(kind = ChannelTabKind.Videos, items = listOf(playlist("pl"), video("v")))),
                )

            val watchedOnly = source(script(), watchState = WatchState.WATCHED, watched = { false }).loadPage()
            val unwatchedOnly = source(script(), watchState = WatchState.UNWATCHED, watched = { true }).loadPage()

            assertThat(watchedOnly.data).containsExactly(playlist("pl"))
            assertThat(unwatchedOnly.data).containsExactly(playlist("pl"))
        }

    @Test
    fun `only the first request of a load reports the sort bar`() =
        runTest {
            val reported = mutableListOf<ChannelTabContent>()
            val script = chain(pages = 3, perPage = 1)
            val paging =
                FeedTabPagingSource(
                    browseId = "UCc",
                    params = "videos",
                    kind = ChannelTabKind.Videos,
                    onPageLoaded = { reported += it },
                    loadPage = script.loader,
                    loadContext = Dispatchers.Unconfined,
                    watchState = WatchState.UNWATCHED,
                )

            paging.loadPage()

            assertThat(script.requested).hasSize(3)
            assertThat(reported).hasSize(1)
        }
}
