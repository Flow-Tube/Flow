package io.github.aedev.flow.data.subscriptions

import io.github.aedev.flow.data.model.Video

/**
 * One channel of a group's older uploads. Only uploads older than [floor], the oldest the feed
 * already stores for the channel, are backlog. [oldestSeen] is the oldest date read off its tab so
 * far, so every upload it has not read yet is older than that.
 */
internal data class BacklogChannel(
    val channelId: String,
    val floor: Long,
    val continuation: String? = null,
    val oldestSeen: Long = Long.MAX_VALUE,
    val buffered: List<Video> = emptyList(),
    val started: Boolean = false,
    val exhausted: Boolean = false,
)

/**
 * A group's older uploads across its channels, released newest first. [knownIds] are the uploads
 * the feed or an earlier page already shows.
 */
internal data class GroupBacklog(
    val channels: List<BacklogChannel>,
    val knownIds: Set<String>,
) {
    /**
     * The newest date an unread upload could still have: the newest [BacklogChannel.oldestSeen]
     * among channels with pages left. Anything buffered at or above it is safe to show in order.
     */
    val frontier: Long
        get() = channels.filter { !it.exhausted }.maxOfOrNull { it.oldestSeen } ?: Long.MIN_VALUE

    val isDone: Boolean
        get() = channels.all { it.exhausted && it.buffered.isEmpty() }

    /** The channel whose next page moves [frontier] down, or null when every channel is read out. */
    fun nextToRead(): BacklogChannel? = channels.filter { !it.exhausted }.maxByOrNull { it.oldestSeen }

    /** Takes out every buffered upload the [frontier] lets through, newest first. */
    fun release(): Pair<List<Video>, GroupBacklog> {
        val frontier = frontier
        val out =
            channels
                .flatMap { channel -> channel.buffered.filter { it.timestamp >= frontier } }
                .sortedByDescending { it.timestamp }
                .distinctBy { it.id }
        if (out.isEmpty()) return out to this
        val rest = channels.map { channel -> channel.copy(buffered = channel.buffered.filter { it.timestamp < frontier }) }
        return out to GroupBacklog(rest, knownIds + out.map { it.id })
    }

    /** Folds one page of [channelId]'s tab in; a failed read stops that channel. */
    fun withPage(
        channelId: String,
        page: ChannelUploadsPage?,
    ): GroupBacklog =
        copy(
            channels =
                channels.map { channel ->
                    when {
                        channel.channelId != channelId -> channel
                        page == null -> channel.copy(started = true, exhausted = true)
                        else -> channel.withPage(page, knownIds)
                    }
                },
        )
}

private fun BacklogChannel.withPage(
    page: ChannelUploadsPage,
    knownIds: Set<String>,
): BacklogChannel {
    // A tab row with no date is a premiere or a stream still to come, which the feed already shows.
    val dated = page.videos.filter { it.timestamp > 0L }
    val oldest = dated.minOfOrNull { it.timestamp }
    val bufferedIds = buffered.mapTo(HashSet()) { it.id }
    val older = dated.filter { it.timestamp < floor && it.id !in knownIds && it.id !in bufferedIds }
    return copy(
        started = true,
        continuation = page.continuation,
        oldestSeen = minOf(oldestSeen, oldest ?: oldestSeen),
        buffered = (buffered + older).sortedByDescending { it.timestamp },
        exhausted = page.continuation == null || oldest == null,
    )
}
