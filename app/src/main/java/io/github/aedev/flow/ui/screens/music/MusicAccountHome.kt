package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.recommendation.MusicRecommendationAlgorithm
import io.github.aedev.flow.data.recommendation.MusicSection
import io.github.aedev.flow.innertube.pages.HomePage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Music home from the signed-in account's own home instead of Flow's, when the build offers it and the viewer chose
 * it. It is parsed into the same sections, never written to Flow's music home cache, and its pages come from the
 * account too. When it cannot load, Flow's own home shows.
 */
internal class MusicAccountHome(
    private val feeds: AccountFeeds?,
    private val source: Flow<HomeSource>,
    private val algorithm: MusicRecommendationAlgorithm,
) {
    /** The sections on screen came from the account, so their next page must too. */
    @Volatile
    var isActive = false
        private set

    val isOffered: Boolean get() = feeds != null

    /** The chips the account's home offered with its first page, which filter the account's home, not Flow's. */
    @Volatile
    var chips: List<HomePage.Chip> = emptyList()
        private set

    /** How many shelves the account's first page held, which lead its home. */
    @Volatile
    var lead = 0
        private set

    suspend fun isChosen(): Boolean = feeds != null && source.first() == HomeSource.ACCOUNT && feeds.currentAccountKey() != null

    /**
     * The account's first page with the [PRELOADED_PAGES] after it, as YouTube Music's own app opens with more than
     * the handful of shelves one page holds; null when Flow's own home should show instead.
     */
    suspend fun firstPageIfChosen(): Pair<List<MusicSection>, String?>? {
        val home = if (isChosen()) feeds?.musicHome(continuation = null)?.getOrNull() else null
        chips = home?.chips.orEmpty().filter { it.endpoint?.params != null }
        val first = home?.let { algorithm.parseHomeSections(it, withArtists = true) to it.continuation }
        isActive = !first?.first.isNullOrEmpty()
        if (first == null || !isActive) return null
        var sections = first.first
        lead = sections.size
        var continuation = first.second
        repeat(PRELOADED_PAGES) {
            val next = continuation ?: return@repeat
            val (more, after) = nextPage(next)
            sections = sections + more
            continuation = after
        }
        return sections to continuation
    }

    /** The account's home filtered by one of its [chips]. */
    suspend fun chipPage(chip: HomePage.Chip): Pair<List<MusicSection>, String?> =
        feeds
            ?.musicHome(continuation = null, params = chip.endpoint?.params)
            ?.getOrNull()
            ?.let { algorithm.parseHomeSections(it, withArtists = true) to it.continuation }
            ?: (emptyList<MusicSection>() to null)

    suspend fun nextPage(continuation: String): Pair<List<MusicSection>, String?> =
        feeds
            ?.musicHome(continuation)
            ?.getOrNull()
            ?.let { algorithm.parseHomeSections(it, withArtists = true) to it.continuation }
            ?: (emptyList<MusicSection>() to null)

    /** Each change of the viewer's choice or of the account, after the first. */
    fun changes(): Flow<Unit> {
        val feeds = feeds ?: return emptyFlow()
        return combine(source, feeds.accountKey, ::Pair).distinctUntilChanged().drop(1).map { }
    }
}

private const val PRELOADED_PAGES = 2
