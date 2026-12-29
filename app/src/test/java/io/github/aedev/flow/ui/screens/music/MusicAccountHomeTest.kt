package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.MusicSection
import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.pages.HomePage
import io.github.aedev.flow.innertube.pages.WebGridPage
import io.github.aedev.flow.innertube.pages.reel.ReelSequencePage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicAccountHomeTest {
    private val requests = mutableListOf<String>()
    private var stored: String? = null

    private fun page(
        vararg shelves: String,
        next: String? = null,
        chips: List<HomePage.Chip>? = null,
    ) = HomePage(chips, shelves.map { HomePage.Section(it, null, null, null, emptyList()) }, next)

    private fun chip(title: String) = HomePage.Chip(title, BrowseEndpoint("FEmusic_home", "p-$title"), null)

    private val pages =
        mapOf(
            "first" to page("Song mixes", "Covers", next = "c1", chips = listOf(chip("Relax"), chip("Energize"))),
            "c1" to page("Forgotten favorites"),
            "p-Relax" to page("Calm songs", "Chill mixes", next = "r1"),
            "r1" to page("Rainy day", "Covers"),
            "p-Energize" to page("Workout"),
        )

    private val feeds =
        object : AccountFeeds {
            override val homeLabel = R.string.app_name
            override val musicHomeLabel = R.string.app_name
            override val accountKey: Flow<String?> = flowOf("account")

            override suspend fun currentAccountKey() = "account"

            override suspend fun homePage(continuation: String?): Result<WebGridPage> = error("not asked")

            override suspend fun shortsPage(sequenceParams: String?): Result<ReelSequencePage> = error("not asked")

            override suspend fun musicHome(
                continuation: String?,
                params: String?,
            ): Result<HomePage> {
                val key = continuation ?: params ?: "first"
                requests += key
                return Result.success(pages.getValue(key))
            }

            override suspend fun musicBrowse(
                browseId: String,
                params: String?,
            ): Result<HomePage> {
                requests += "$browseId/$params"
                return Result.success(page("Mixed for you", "More mixes"))
            }

            override suspend fun savedMusicHome() = stored

            override suspend fun saveMusicHome(snapshot: String) {
                stored = snapshot
            }
        }

    private val home =
        MusicAccountHome(feeds, MutableStateFlow(HomeSource.ACCOUNT)) { page ->
            page.sections.map { MusicSection(it.title, label = it.label, tracks = listOf(track(it.title))) }
        }

    private fun track(id: String) = MusicTrack(videoId = id, title = id, artist = "", thumbnailUrl = "", duration = 0)

    private suspend fun walkToTheEnd(): List<MusicSection> {
        val shelves = mutableListOf<MusicSection>()
        while (true) shelves += home.more(home.cursor ?: return shelves).orEmpty()
    }

    @Test
    fun `the home's own pages come first, then each chip in YouTube Music's order, its first shelf labelled`() =
        runTest {
            val first = home.firstPageIfChosen()

            assertThat(first?.map { it.title }).containsExactly("Song mixes", "Covers").inOrder()
            assertThat(home.lead).isEqualTo(2)
            val rest = walkToTheEnd()
            assertThat(rest.map { it.title })
                .containsExactly("Forgotten favorites", "Calm songs", "Chill mixes", "Rainy day", "Workout")
                .inOrder()
            assertThat(rest.map { it.label }).containsExactly(null, "Relax", null, null, "Energize").inOrder()
            assertThat(requests).containsExactly("first", "c1", "p-Relax", "r1", "p-Energize").inOrder()
            assertThat(home.cursor).isNull()
        }

    @Test
    fun `a second ask for a page already fetched fetches nothing`() =
        runTest {
            home.firstPageIfChosen()

            assertThat(home.more("c1")).isNotNull()
            assertThat(home.more("c1")).isNull()
            assertThat(requests.count { it == "c1" }).isEqualTo(1)
        }

    @Test
    fun `an item already on the home is not shown again, and a shelf left with nothing goes`() {
        val seen = HashSet<String>()
        val first = listOf(MusicSection("Mixes", tracks = listOf(track("a"), track("b"))))
        val later =
            listOf(
                MusicSection("Again", tracks = listOf(track("b"), track("c"))),
                MusicSection("Same", tracks = listOf(track("a"), track("VLc"))),
            )

        assertThat(first.unseenBy(seen)).isEqualTo(first)
        val shown = later.unseenBy(seen)
        assertThat(shown.map { it.title }).containsExactly("Again")
        assertThat(shown.single().tracks.map { it.videoId }).containsExactly("c")
    }

    @Test
    fun `the next open draws the shelves last shown, until its own first page is in`() =
        runTest {
            home.firstPageIfChosen()
            walkToTheEnd()
            val reopened =
                MusicAccountHome(feeds, MutableStateFlow(HomeSource.ACCOUNT)) { page ->
                    page.sections.map { MusicSection(it.title, label = it.label, tracks = listOf(track(it.title))) }
                }

            val saved = reopened.saved()
            assertThat(saved?.lead).isEqualTo(2)
            assertThat(saved?.sections?.map { it.title })
                .containsExactly("Song mixes", "Covers", "Forgotten favorites", "Calm songs", "Chill mixes", "Rainy day", "Workout")
                .inOrder()
            assertThat(saved?.sections?.get(3)?.label).isEqualTo("Relax")
            reopened.firstPageIfChosen()
            assertThat(reopened.saved()).isNull()
        }

    @Test
    fun `a shelf grows from the page behind its More, keeping what it held and adding only the new`() =
        runTest {
            val shelf =
                MusicSection(
                    "Mixed for you",
                    tracks = listOf(track("Mixed for you"), track("Supermix")),
                    moreBrowseId = "FEmusic_mixed_for_you",
                    moreParams = "p",
                )

            val grown = home.grown(shelf)

            assertThat(grown?.tracks?.map { it.videoId }).containsExactly("Mixed for you", "Supermix", "More mixes").inOrder()
            assertThat(grown?.moreBrowseId).isNull()
            assertThat(requests).containsExactly("FEmusic_mixed_for_you/p")
            assertThat(home.grown(shelf.copy(moreBrowseId = null))).isNull()
        }
}
