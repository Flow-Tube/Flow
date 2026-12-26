package io.github.aedev.flow.data.subscriptions

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.SubscriptionFeedMerger.preservingEnrichedMetadata

/**
 * What the player lookups found for feed rows, kept for lists read before the lookups finished: a
 * refresh's preview and the rows it is about to store (#2573). Holds the newest [capacity] rows.
 */
internal class LookedUpRows(
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val rows = LinkedHashMap<String, Video>()

    fun remember(videos: Collection<Video>) =
        synchronized(rows) {
            videos.forEach { video ->
                rows.remove(video.id)
                rows[video.id] = video
            }
            while (rows.size > capacity) rows.remove(rows.keys.first())
        }

    /** [videos] with what the lookups found where they still lack it; the lookups are kept. */
    fun fillMissing(videos: List<Video>): List<Video> {
        val known = synchronized(rows) { if (rows.isEmpty()) return videos else HashMap(rows) }
        return videos.map { video -> known[video.id]?.let { video.preservingEnrichedMetadata(it) } ?: video }
    }

    /** [written] with each lookup folded in as the stored row would have had it; those lookups are dropped. */
    fun takeInto(written: List<Video>): List<Video> =
        synchronized(rows) {
            if (rows.isEmpty()) written else written.map { row -> rows.remove(row.id)?.let(row::withPlayerMetadata) ?: row }
        }

    fun clear() = synchronized(rows) { rows.clear() }

    private companion object {
        const val DEFAULT_CAPACITY = 500
    }
}
