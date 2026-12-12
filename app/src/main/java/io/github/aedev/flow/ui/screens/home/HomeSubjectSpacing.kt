package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.CooledSubjects

/** Cards one search or one related seed may put on a load-more page while another source can fill it (#2102). */
internal const val PAGE_SUBJECT_CAP = 3

private const val SUBJECT_RUN = 2
private const val SUBJECT_LOOKAHEAD = 12

/**
 * What makes two cards the same subject: the search or the watched video that brought them, or
 * their strongest topic.
 */
internal fun subjectKeys(
    origin: HomeCardOrigin?,
    topic: String?,
): Set<String> =
    buildSet {
        val detail = origin?.detail?.takeIf { it.isNotBlank() }
        if (detail != null && origin.kind == HomeCardOrigin.Kind.SEARCH) add(searchSubject(detail))
        if (detail != null && origin.kind == HomeCardOrigin.Kind.RELATED) add(seedSubject(detail))
        if (!topic.isNullOrBlank()) add("topic:$topic")
    }

internal fun searchSubject(query: String) = "search:$query"

internal fun seedSubject(seed: String) = "seed:$seed"

/**
 * [spaceByChannel] that also keeps one subject from taking more than [SUBJECT_RUN] places in a row.
 * A card waits while the cards just before it all share one of its [keysOf], as long as one of the
 * next [SUBJECT_LOOKAHEAD] can take the place, so nothing is dropped and a feed with one subject
 * keeps its order. [recentChannels] and [recentSubjects] are the tail already on screen. The first
 * [exemptTop] places (uploads pinned on purpose) follow the channel rule only.
 */
internal fun spaceBySubject(
    videos: List<Video>,
    keysOf: (Video) -> Set<String>,
    gap: Int = 1,
    recentChannels: List<String> = emptyList(),
    recentSubjects: List<Set<String>> = emptyList(),
    exemptTop: Int = 0,
): List<Video> {
    if (videos.size < 2) return videos
    val remaining = videos.toMutableList()
    val out = ArrayList<Video>(videos.size)
    val channels = ArrayDeque<String>()
    val subjects = ArrayDeque<Set<String>>()
    recentChannels.takeLast(gap).forEach(channels::addLast)
    recentSubjects.takeLast(SUBJECT_RUN).forEach(subjects::addLast)

    fun channelFree(video: Video) = video.channelId.isBlank() || video.channelId !in channels

    fun subjectFree(video: Video) =
        out.size < exemptTop ||
            subjects.size < SUBJECT_RUN ||
            keysOf(video).none { key -> subjects.all { key in it } }

    while (remaining.isNotEmpty()) {
        val near = minOf(remaining.size, SUBJECT_LOOKAHEAD)
        var index = (0 until near).firstOrNull { channelFree(remaining[it]) && subjectFree(remaining[it]) } ?: -1
        if (index < 0) index = remaining.indexOfFirst(::channelFree)
        val pick = remaining.removeAt(index.coerceAtLeast(0))
        out.add(pick)
        if (pick.channelId.isNotBlank()) {
            channels.addLast(pick.channelId)
            while (channels.size > gap) channels.removeFirst()
        }
        subjects.addLast(keysOf(pick))
        while (subjects.size > SUBJECT_RUN) subjects.removeFirst()
    }
    return out
}

/** [this] with the cards on a resting subject moved to the end, so they fill a page only when nothing else does (#1388). */
internal fun List<Video>.restingLast(cooled: CooledSubjects): List<Video> {
    if (cooled.isEmpty) return this
    val (awake, resting) = partition { !cooled.isResting(it.title) }
    return awake + resting
}

/**
 * The cards each search or seed has on one load-more page. One that reached [cap] yields to the
 * next source, and what it could not place waits: it fills the page only when nothing else does.
 */
internal class PageSubjects(
    private val cap: Int = PAGE_SUBJECT_CAP,
    private val cooled: CooledSubjects = CooledSubjects.NONE,
) {
    private val counts = HashMap<String, Int>()
    private val cooledCounts = HashMap<String, Int>()
    private val waiting = LinkedHashMap<String, Pair<Video, FeedSource>>()

    /** The candidates of one [source], whose subject is the search or seed [subjectOf] names. */
    inner class Lane(
        private val source: FeedSource,
        private val subjectOf: (Video) -> String?,
    ) {
        fun admits(video: Video): Boolean {
            val cooledSubject = cooled.subjectOf(video.title)
            if (cooledSubject != null && (cooledCounts[cooledSubject] ?: 0) >= cooled.pageLimit(cooledSubject)) return false
            return subjectOf(video)?.let { (counts[it] ?: 0) < cap } ?: true
        }

        fun placed(video: Video) {
            subjectOf(video)?.let { counts.merge(it, 1, Int::plus) }
            cooled.subjectOf(video.title)?.let { cooledCounts.merge(it, 1, Int::plus) }
        }

        fun hold(video: Video) {
            waiting.putIfAbsent(video.id, video to source)
        }
    }

    fun placed(subject: String) {
        counts.merge(subject, 1, Int::plus)
    }

    fun waiting(): List<Video> = waiting.values.map { it.first }

    fun sourceOf(videoId: String): FeedSource? = waiting[videoId]?.second
}
