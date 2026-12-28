/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

/**
 * A channel is not a topic (#907). A creator who signs each title teaches their own name, and a
 * search of that name brings back that one channel. The interest is what the channel makes: the
 * keys its watched videos share and the rest of the history rarely holds, so a viewer of one
 * eating-challenge channel is shown eating challenges, whoever made them.
 */
internal object NeuroChannelInterests {
    /** A key is a channel's name once this many watched titles of the channel hold it... */
    const val MIN_NAMED = 2

    /** ...and at least this share of every title holding it is the channel's own: "netflix" in a review of a show is the topic. */
    const val NAME_SHARE = 0.75

    /** A channel says what it makes from this many watched videos. */
    const val MIN_VIDEOS = 3

    /** What a channel makes is in this share of its watched videos, [MAKES_LIFT] times as often as in the history at large. */
    const val MAKES_SHARE = 0.4
    const val MAKES_LIFT = 3.0
    const val MAX_MAKES = 2

    /** [names] gives each key that is a channel's name that channel, and [makes] what the channel makes, when its videos tell. */
    class Channels(
        val names: Map<String, String>,
        val makes: Map<String, List<String>>,
    ) {
        /** The keys that stand for the channel named [key]; none when [key] names no channel or its videos share nothing. */
        fun inPlaceOf(key: String): List<String> = names[key]?.let(makes::get).orEmpty()

        /** These with none of [keys] taken for a name: what the viewer picked is a topic, whoever is named after it. */
        fun without(keys: Set<String>): Channels = if (names.keys.none { it in keys }) this else Channels(names - keys, makes)

        companion object {
            val NONE = Channels(emptyMap(), emptyMap())
        }
    }

    /** Reads [watched]; [tagKeys] turns a creator tag into the keys it stands for. */
    fun of(
        watched: Collection<NeuroContentStore.StoredWatch>,
        tagKeys: (String) -> List<String> = { emptyList() },
    ): Channels {
        val held = HashMap<String, Int>()
        val named = HashMap<String, HashMap<String, Int>>()
        val seen = HashMap<String, Int>()
        val byChannel = HashMap<String, MutableList<Set<String>>>()
        var videos = 0
        watched.forEach { watch ->
            val keys = (watch.keys + watch.words).toSet()
            keys.forEach { held.merge(it, 1, Int::plus) }
            if (watch.by.isNotEmpty()) {
                keys.forEach {
                    if (isName(
                            it,
                            watch.by,
                        )
                    ) {
                        named.getOrPut(it) { HashMap() }.merge(watch.by, 1, Int::plus)
                    }
                }
            }
            if (watch.share < NeuroSubjects.WATCHED_SHARE) return@forEach
            val all = keys + watch.tags.flatMap(tagKeys)
            videos++
            all.forEach { seen.merge(it, 1, Int::plus) }
            if (watch.by.isNotEmpty()) byChannel.getOrPut(watch.by) { ArrayList() } += all
        }
        val names = HashMap<String, String>()
        named.forEach { (key, channels) ->
            val (channel, count) =
                channels.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key },
                    ).first()
            if (count >= MIN_NAMED && count >= NAME_SHARE * held.getValue(key)) names[key] = channel
        }
        val makes = HashMap<String, List<String>>()
        names.values.distinct().forEach { channel ->
            val made = made(channel, byChannel[channel].orEmpty(), seen, videos, names.keys)
            if (made.isNotEmpty()) makes[channel] = made
        }
        return Channels(names, makes)
    }

    private fun isName(
        key: String,
        channel: String,
    ): Boolean = key == channel || (' ' in key && " $channel ".contains(" $key "))

    private fun made(
        channel: String,
        rows: List<Set<String>>,
        seen: Map<String, Int>,
        videos: Int,
        names: Set<String>,
    ): List<String> {
        if (rows.size < MIN_VIDEOS) return emptyList()
        val counts = HashMap<String, Int>()
        rows.forEach { keys -> keys.forEach { if (it !in names && !isName(it, channel)) counts.merge(it, 1, Int::plus) } }
        val shared =
            counts
                .filter { (key, count) ->
                    val share = count.toDouble() / rows.size
                    count >= MIN_NAMED && share >= MAKES_SHARE && share >= MAKES_LIFT * seen.getValue(key) / videos
                }.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { ' ' in it.key }.thenByDescending { it.value }.thenBy { it.key })
                .map { it.key }
        val inPhrase = shared.filter { ' ' in it }.flatMapTo(HashSet()) { it.split(' ') }
        return shared.filter { it !in inPhrase }.take(MAX_MAKES)
    }
}
