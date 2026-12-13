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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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

    /** The next page of the account's home, null once it has no more. */
    @Volatile
    var cursor: String? = null
        private set

    /** The account's first page, alone so a slow later page never costs it; null when Flow's own home should show. */
    suspend fun firstPageIfChosen(): List<MusicSection>? {
        val home = if (isChosen()) feeds?.musicHome(continuation = null)?.getOrNull() else null
        chips = home?.chips.orEmpty().filter { it.endpoint?.params != null }
        val sections = home?.let { algorithm.parseHomeSections(it, withArtists = true) }.orEmpty()
        isActive = sections.isNotEmpty()
        if (!isActive) return null
        lead = sections.size
        cursor = home?.continuation
        return sections
    }

    private val walk = Mutex()

    /**
     * The shelves after those on screen, empty once the home has no more; null when [expected] is no longer the
     * cursor, as a second ask for the same page finds once the first has fetched it.
     */
    suspend fun more(expected: String): List<MusicSection>? =
        walk.withLock {
            val next = cursor?.takeIf { it == expected } ?: return@withLock null
            val (sections, after) = nextPage(next)
            cursor = after
            sections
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
