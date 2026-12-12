package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.recommendation.MusicRecommendationAlgorithm
import io.github.aedev.flow.data.recommendation.MusicSection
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

    suspend fun isChosen(): Boolean = feeds != null && source.first() == HomeSource.ACCOUNT && feeds.currentAccountKey() != null

    /** The account's first page, or null when Flow's own home should show instead. */
    suspend fun firstPageIfChosen(): Pair<List<MusicSection>, String?>? {
        val page =
            if (isChosen()) {
                feeds?.musicHome(continuation = null)?.getOrNull()?.let { algorithm.parseHomeSections(it) to it.continuation }
            } else {
                null
            }
        isActive = !page?.first.isNullOrEmpty()
        return page?.takeIf { isActive }
    }

    suspend fun nextPage(continuation: String): Pair<List<MusicSection>, String?> =
        feeds
            ?.musicHome(continuation)
            ?.getOrNull()
            ?.let { algorithm.parseHomeSections(it) to it.continuation }
            ?: (emptyList<MusicSection>() to null)

    /** Each change of the viewer's choice or of the account, after the first. */
    fun changes(): Flow<Unit> {
        val feeds = feeds ?: return emptyFlow()
        return combine(source, feeds.accountKey, ::Pair).distinctUntilChanged().drop(1).map { }
    }
}
