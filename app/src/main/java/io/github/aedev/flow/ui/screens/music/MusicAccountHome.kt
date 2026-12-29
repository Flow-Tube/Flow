package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.music.model.MusicTrack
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
 * account too. Once the home runs out it carries on through its chips in YouTube Music's order, each chip's first
 * shelf labelled with the chip. When it cannot load, Flow's own home shows.
 */
internal class MusicAccountHome(
    private val feeds: AccountFeeds?,
    private val source: Flow<HomeSource>,
    private val parse: (HomePage) -> List<MusicSection>,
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

    /** What comes after the shelves on screen: the next page, or the chip whose turn it is; null at the end. */
    @Volatile
    var cursor: String? = null
        private set

    private val walk = Mutex()
    private val chipsLeft = ArrayDeque<HomePage.Chip>()
    private val seen = HashSet<String>()
    private var kept = emptyList<MusicSection>()

    /** The account's home as last shown here, to draw before its first page arrives; null once that page is in. */
    suspend fun saved(): MusicAccountHomeSnapshot? =
        if (isActive || !isChosen()) null else feeds?.savedMusicHome()?.let(MusicAccountHomeSnapshot::decode)

    suspend fun isChosen(): Boolean = feeds != null && source.first() == HomeSource.ACCOUNT && feeds.currentAccountKey() != null

    /** The account's first page, alone so a slow later page never costs it; null when Flow's own home should show. */
    suspend fun firstPageIfChosen(): List<MusicSection>? =
        walk.withLock {
            val home = if (isChosen()) feeds?.musicHome(continuation = null)?.getOrNull() else null
            chips = home?.chips.orEmpty().filter { it.endpoint?.params != null }
            seen.clear()
            val sections = home?.let(parse).orEmpty().unseenBy(seen)
            isActive = sections.isNotEmpty()
            if (!isActive) return@withLock null
            lead = sections.size
            chipsLeft.clear()
            chipsLeft.addAll(chips)
            cursor = home?.continuation ?: chipTurn()
            kept = emptyList()
            keep(sections)
            sections
        }

    /**
     * The shelves after those on screen, empty once nothing more came; null when [expected] is no longer the
     * cursor, as a second ask for the same page finds once the first has fetched it.
     */
    suspend fun more(expected: String): List<MusicSection>? =
        walk.withLock {
            val next = cursor?.takeIf { it == expected } ?: return@withLock null
            val chip = if (next.startsWith(CHIP_TURN)) chipsLeft.removeFirstOrNull() else null
            val (sections, after) = if (chip != null) chipPage(chip) else nextPage(next)
            cursor = after ?: chipTurn()
            val fresh = sections.unseenBy(seen)
            (if (chip != null) fresh.labelledWith(chip) else fresh).also { keep(it) }
        }

    /** The account's home filtered by one of its [chips]. */
    suspend fun chipPage(chip: HomePage.Chip): Pair<List<MusicSection>, String?> =
        feeds
            ?.musicHome(continuation = null, params = chip.endpoint?.params)
            ?.getOrNull()
            ?.let { parse(it) to it.continuation }
            ?: (emptyList<MusicSection>() to null)

    suspend fun nextPage(continuation: String): Pair<List<MusicSection>, String?> =
        feeds
            ?.musicHome(continuation)
            ?.getOrNull()
            ?.let { parse(it) to it.continuation }
            ?: (emptyList<MusicSection>() to null)

    /**
     * [section] with the items of the page behind its "More" that it does not hold yet, and no "More" left to follow;
     * null when that page could not be read.
     */
    suspend fun grown(section: MusicSection): MusicSection? {
        val browseId = section.moreBrowseId ?: return null
        val page = feeds?.musicBrowse(browseId, section.moreParams)?.getOrNull() ?: return null
        val held = section.tracks.mapTo(HashSet()) { it.homeItemKey() }
        val more = parse(page).flatMap { it.tracks }.filter { held.add(it.homeItemKey()) }
        return section.copy(tracks = section.tracks + more, moreBrowseId = null, moreParams = null)
    }

    /** Each change of the viewer's choice or of the account, after the first. */
    fun changes(): Flow<Unit> {
        val feeds = feeds ?: return emptyFlow()
        return combine(source, feeds.accountKey, ::Pair).distinctUntilChanged().drop(1).map { }
    }

    private suspend fun keep(sections: List<MusicSection>) {
        if (sections.isEmpty() || kept.size >= MusicAccountHomeSnapshot.SHELVES) return
        kept = kept + sections
        feeds?.saveMusicHome(MusicAccountHomeSnapshot.of(kept, lead).encode())
    }

    private fun List<MusicSection>.labelledWith(chip: HomePage.Chip): List<MusicSection> {
        val first = firstOrNull() ?: return this
        val label = listOfNotNull(chip.title, first.label).joinToString(LABEL_SEPARATOR)
        return listOf(first.copy(label = label)) + drop(1)
    }

    private fun chipTurn(): String? = chipsLeft.firstOrNull()?.let { CHIP_TURN + it.title }

    private companion object {
        const val CHIP_TURN = "chip:"
        const val LABEL_SEPARATOR = " · "
    }
}

/** These shelves without anything already in [seen], which then holds it too; a shelf left with nothing is dropped. */
internal fun List<MusicSection>.unseenBy(seen: MutableSet<String>): List<MusicSection> =
    mapNotNull { section ->
        val fresh = section.tracks.filter { seen.add(it.homeItemKey()) }
        when {
            fresh.isEmpty() -> null
            fresh.size == section.tracks.size -> section
            else -> section.copy(tracks = fresh)
        }
    }

private fun MusicTrack.homeItemKey(): String = "$itemType:${videoId.removePrefix("VL")}"
