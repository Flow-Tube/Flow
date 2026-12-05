package io.github.aedev.flow.data.contentfilter

import androidx.paging.PagingSource
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.paging.FeedTabPageLoader
import io.github.aedev.flow.data.paging.FeedTabPagingSource
import io.github.aedev.flow.data.paging.SearchPageLoader
import io.github.aedev.flow.data.paging.SearchPagingSource
import io.github.aedev.flow.data.paging.SearchResultItem
import io.github.aedev.flow.data.recommendation.FeedExclusions
import io.github.aedev.flow.innertube.pages.channel.ChannelTabContent
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedShelf
import io.github.aedev.flow.innertube.pages.search.SearchResultsPage
import io.github.aedev.flow.innertube.pages.search.SearchSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MembersOnlyFilterTest {
    private fun video(
        id: String,
        membersOnly: Boolean = false,
    ) = Video(
        id = id,
        title = id,
        channelName = "c",
        channelId = "UCc",
        thumbnailUrl = "",
        duration = 60,
        viewCount = 1,
        uploadDate = "",
        membersOnlyText = if (membersOnly) "Members only" else null,
    )

    @Test
    fun `members-only videos are hidden only while the switch is on`() {
        val members = video("m", membersOnly = true)

        assertThat(FeedExclusions().hides(members)).isFalse()
        assertThat(FeedExclusions(hideMembersOnly = true).hides(members)).isTrue()
        assertThat(FeedExclusions(hideMembersOnly = true).hides(video("v"))).isFalse()
        assertThat(FeedExclusions(hideMembersOnly = true).hidesFromRecommendations(members)).isTrue()
    }

    @Test
    fun `the switch alone makes the exclusions non-empty and survives hiding more channels`() {
        val exclusions = FeedExclusions(hideMembersOnly = true)

        assertThat(exclusions.isEmpty).isFalse()
        assertThat(FeedExclusions().isEmpty).isTrue()
        assertThat(exclusions.hidingChannels(setOf("UCother")).hides(video("m", membersOnly = true))).isTrue()
    }

    @Test
    fun `the filter follows the preference`() =
        runTest {
            val preference = MutableStateFlow(false)
            val filter = MembersOnlyFilter(preference, backgroundScope)

            assertThat(filter.current()).isFalse()
            preference.value = true
            testScheduler.runCurrent()

            assertThat(filter.current()).isTrue()
        }

    @Test
    fun `a shelf of only members-only videos is dropped and a mixed one keeps the rest`() {
        val shelves =
            listOf(
                FeedShelf(id = "a", title = "All members", items = listOf(FeedItem.VideoItem(video("m1", membersOnly = true)))),
                FeedShelf(
                    id = "b",
                    title = "Mixed",
                    items = listOf(FeedItem.VideoItem(video("m2", membersOnly = true)), FeedItem.VideoItem(video("v"))),
                ),
            )

        val kept = shelves.withoutMembersOnly()

        assertThat(kept.map { it.id }).containsExactly("b")
        assertThat(kept.single().items.map { (it as FeedItem.VideoItem).video.id }).containsExactly("v")
    }

    @Test
    fun `a channel tab page of only members-only videos reads on to the next page`() =
        runTest {
            val pages =
                mapOf(
                    null to tabPage("t1", video("m1", true), video("m2", true)),
                    "t1" to tabPage("t2", *(1..6).map { video("v$it") }.toTypedArray()),
                )
            val requested = mutableListOf<String?>()
            val source =
                FeedTabPagingSource(
                    browseId = "UCc",
                    params = "videos",
                    kind = ChannelTabKind.Videos,
                    loadPage =
                        FeedTabPageLoader { continuation, _ ->
                            requested += continuation
                            Result.success(pages.getValue(continuation))
                        },
                    loadContext = Dispatchers.Unconfined,
                    hideMembersOnly = true,
                )

            val page = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page

            assertThat(requested).containsExactly(null, "t1").inOrder()
            assertThat(page.data.none { it.isMembersOnly() }).isTrue()
            assertThat(page.data).hasSize(6)
        }

    @Test
    fun `a channel tab keeps members-only videos while the switch is off`() =
        runTest {
            val source =
                FeedTabPagingSource(
                    browseId = "UCc",
                    params = "videos",
                    kind = ChannelTabKind.Videos,
                    loadPage = FeedTabPageLoader { _, _ -> Result.success(tabPage(null, video("m1", true), video("v1"))) },
                    loadContext = Dispatchers.Unconfined,
                )

            val page = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page

            assertThat(page.data).hasSize(2)
        }

    @Test
    fun `a search page of only members-only videos reads on to the next page`() =
        runTest {
            val pages =
                mapOf(
                    null to searchPage("s1", video("m1", true), video("m2", true)),
                    "s1" to searchPage("s2", *(1..6).map { video("v$it") }.toTypedArray()),
                )
            val requested = mutableListOf<String?>()
            val source =
                SearchPagingSource(
                    query = "kiln",
                    loadPage =
                        SearchPageLoader { _, _, continuation ->
                            requested += continuation
                            pages.getValue(continuation)
                        },
                    loadContext = Dispatchers.Unconfined,
                    exclusions = { FeedExclusions(hideMembersOnly = true) },
                )

            val page = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page

            assertThat(requested).containsExactly(null, "s1").inOrder()
            assertThat(page.data.filterIsInstance<SearchResultItem.VideoResult>().map { it.video.id })
                .containsExactly("v1", "v2", "v3", "v4", "v5", "v6")
        }

    private fun tabPage(
        continuation: String?,
        vararg videos: Video,
    ) = ChannelTabContent(kind = ChannelTabKind.Videos, items = videos.map { FeedItem.VideoItem(it) }, continuation = continuation)

    private fun searchPage(
        continuation: String?,
        vararg videos: Video,
    ) = SearchResultsPage(sections = videos.map { SearchSection.Result(FeedItem.VideoItem(it)) }, continuation = continuation)
}
