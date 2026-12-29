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

import kotlin.math.sqrt

/**
 * What each interest was watched in (#907): the mean title vector of the watched videos whose title
 * held it. Two interests watched in titles about the same thing sit close whatever words name
 * them, which their own spelling cannot tell ("Fable" is next to "GPT" here and to "Falling" by
 * its letters), so [NeuroClusters] can group interests by what they are about.
 */
internal object NeuroTopicContexts {
    /**
     * Two groups of interests join while their contexts are this close on average. Set on one
     * viewer's history: looser and unrelated subjects meet, tighter and one subject's models part.
     */
    const val NEAR = 0.45

    /**
     * A word counts in full for a card whose title is [CLOSE] to the titles it was watched in, and
     * for [OUT_OF_CONTEXT] of itself from [FAR] down: "sandwich" of a food challenge says little
     * about a recipe. One viewer's marks moved by no more than their noise between settings.
     */
    const val CLOSE = 0.5
    const val FAR = 0.2
    const val OUT_OF_CONTEXT = 0.3

    /** A phrase two watched videos share is something the viewer watches; one video's may be that title's wording. */
    const val SHARED_VIDEOS = 2

    /**
     * A pick gives an interest its context in a search from this closeness. Looser than [NEAR],
     * which puts the pick over a group on screen; on one viewer's history the picks that had
     * nothing to do with an interest stayed under 0.21.
     */
    const val UNDER = 0.3

    /**
     * [vectors] is what each key was watched in and [videos] how many watched videos held it;
     * [alone] counts those where a single word was not part of a phrase of the title.
     */
    class Contexts(
        val vectors: Map<String, FloatArray>,
        val videos: Map<String, Int>,
        val alone: Map<String, Int> = emptyMap(),
    ) {
        /** A word only ever watched inside phrases: "tools" of "open source tools". It is no interest of its own. */
        fun isBound(key: String): Boolean = ' ' !in key && (videos[key] ?: 0) > 0 && (alone[key] ?: 0) == 0

        companion object {
            val NONE = Contexts(emptyMap(), emptyMap())
        }
    }

    /**
     * Every bound word of [contexts] outside [named] with the phrase that stands for it: the one
     * most watched videos used, then the shortest, then one the word ends ("engineering tools"),
     * then the first by spelling.
     */
    fun bound(
        contexts: Contexts,
        named: Set<String>,
    ): Map<String, String> {
        val phrases = HashMap<String, MutableList<String>>()
        contexts.videos.keys.forEach { key -> if (' ' in key) key.split(' ').forEach { phrases.getOrPut(it) { ArrayList() } += key } }
        return phrases
            .filterKeys { it !in named && contexts.isBound(it) }
            .mapValues { (word, held) ->
                held
                    .sortedWith(
                        compareByDescending<String> { contexts.videos[it] ?: 0 }
                            .thenBy { phrase -> phrase.count { it == ' ' } }
                            .thenBy { !it.endsWith(" $word") }
                            .thenBy { it },
                    ).first()
            }
    }

    /** How much of a word's weight counts for a card whose title is [closeness] from the word's context. */
    fun inContext(closeness: Double): Double =
        (OUT_OF_CONTEXT + (1.0 - OUT_OF_CONTEXT) * (closeness - FAR) / (CLOSE - FAR)).coerceIn(OUT_OF_CONTEXT, 1.0)

    /** Videos of one channel a phrase needs before it is searched with no other channel behind it. */
    const val OWN_VIDEOS = 4

    /**
     * Phrases only one channel's watched videos wrote, on fewer than [OWN_VIDEOS] of them, each with
     * that number. A series name two videos of a channel share is the channel's own: it ranks that
     * channel's uploads, and a search for it finds nothing else.
     */
    fun oneChannel(watched: Collection<NeuroContentStore.StoredWatch>): Map<String, Int> {
        val videos = HashMap<String, Int>()
        val channels = HashMap<String, MutableSet<String>>()
        watched.forEach { watch ->
            if (watch.share < NeuroSubjects.WATCHED_SHARE) return@forEach
            (watch.keys + watch.words).toSet().forEach { key ->
                if (' ' !in key) return@forEach
                videos.merge(key, 1, Int::plus)
                channels.getOrPut(key) { HashSet() }.add(watch.by)
            }
        }
        return videos.filter { (key, count) ->
            count < OWN_VIDEOS && channels.getValue(key).singleOrNull()?.let(NeuroPlaceholders::namesChannel) == true
        }
    }

    /** The context of every key of the [watched] videos that were watched and not sampled; [plays] holds their title vectors. */
    fun of(
        watched: Map<String, NeuroContentStore.StoredWatch>,
        plays: Map<String, NeuroContentStore.StoredPlay>,
    ): Contexts {
        val sums = HashMap<String, FloatArray>()
        val videos = HashMap<String, Int>()
        val alone = HashMap<String, Int>()
        watched.forEach { (videoId, watch) ->
            if (watch.share < NeuroSubjects.WATCHED_SHARE) return@forEach
            val keys = (watch.keys + watch.words).toSet()
            keys.forEach { videos.merge(it, 1, Int::plus) }
            val inPhrase = keys.filter { ' ' in it }.flatMapTo(HashSet()) { it.split(' ') }
            keys.forEach { if (' ' !in it && it !in inPhrase) alone.merge(it, 1, Int::plus) }
            val title = plays[videoId]?.let { NeuroTitleVectors.unpack(it.v) } ?: return@forEach
            keys.forEach { key ->
                val sum = sums.getOrPut(key) { FloatArray(NeuroTitleVectors.DIMENSIONS) }
                for (i in sum.indices) sum[i] += title[i]
            }
        }
        val vectors = HashMap<String, FloatArray>(sums.size)
        sums.forEach { (key, sum) ->
            var squares = 0.0
            for (value in sum) squares += value * value
            if (squares == 0.0) return@forEach
            val length = sqrt(squares).toFloat()
            vectors[key] = FloatArray(sum.size) { sum[it] / length }
        }
        return Contexts(vectors, videos, alone)
    }

    /**
     * Those of [topics] that have a context, in groups watched in titles about the same thing: the
     * two closest groups join, by the average closeness of their members, until none are within
     * [near]. A topic alone in its group is still listed. The same input always gives the same groups.
     */
    fun groups(
        contexts: Contexts,
        topics: Collection<String>,
        near: Double = NEAR,
    ): List<List<String>> {
        val known = topics.filter { it in contexts.vectors }.distinct().sorted()
        val count = known.size
        if (count == 0) return emptyList()
        val vectors = known.map { contexts.vectors.getValue(it) }
        val closeness =
            Array(count) { a ->
                DoubleArray(count) { b ->
                    if (a ==
                        b
                    ) {
                        0.0
                    } else {
                        NeuroTitleVectors.cosine(vectors[a], vectors[b])
                    }
                }
            }
        val members = Array<MutableList<String>?>(count) { mutableListOf(known[it]) }
        while (true) {
            var first = -1
            var second = -1
            var best = near
            for (a in 0 until count) {
                if (members[a] == null) continue
                for (b in a + 1 until count) {
                    if (members[b] != null && closeness[a][b] > best) {
                        best = closeness[a][b]
                        first = a
                        second = b
                    }
                }
            }
            if (first < 0) break
            val into = members[first] ?: break
            val from = members[second] ?: break
            for (other in 0 until count) {
                if (other == first || other == second || members[other] == null) continue
                val joined = (closeness[first][other] * into.size + closeness[second][other] * from.size) / (into.size + from.size)
                closeness[first][other] = joined
                closeness[other][first] = joined
            }
            into += from
            members[second] = null
        }
        return members.filterNotNull()
    }

    /**
     * [groups] with each single word moved beside the phrase that holds it, when the two were
     * watched in titles no more than [far] apart: "fable" belongs with "claude fable" wherever its
     * own titles put it. Of several phrases the one most watched videos held takes the word, and
     * a phrase of one video takes none.
     */
    fun besidePhrases(
        contexts: Contexts,
        groups: List<List<String>>,
        far: Double = FAR,
    ): List<List<String>> {
        val groupOf = HashMap<String, Int>()
        groups.forEachIndexed { index, group -> group.forEach { groupOf[it] = index } }
        val holding = HashMap<String, MutableList<String>>()
        groupOf.keys.forEach { key -> if (' ' in key) key.split(' ').forEach { holding.getOrPut(it) { ArrayList() } += key } }
        val moved = groups.map { it.toMutableList() }
        groups.forEachIndexed { index, group ->
            group.forEach { word ->
                if (' ' in word) return@forEach
                val own = contexts.vectors[word] ?: return@forEach
                val phrase =
                    holding[word]
                        ?.filter { (contexts.videos[it] ?: 0) >= SHARED_VIDEOS }
                        ?.sortedWith(compareByDescending<String> { contexts.videos[it] ?: 0 }.thenBy { it })
                        ?.firstOrNull { held -> contexts.vectors[held]?.let { NeuroTitleVectors.cosine(own, it) >= far } == true }
                        ?: return@forEach
                val target = groupOf.getValue(phrase)
                if (target != index) {
                    moved[index] -= word
                    moved[target] += word
                }
            }
        }
        return moved.filter { it.isNotEmpty() }
    }

    /** The one of [candidates] whose context is closest to [group]'s on average, when it is within [near]. */
    fun nearest(
        contexts: Contexts,
        group: Collection<String>,
        candidates: Collection<String>,
        near: Double = NEAR,
    ): String? {
        val members = group.mapNotNull { contexts.vectors[it] }
        if (members.isEmpty()) return null
        return candidates
            .sorted()
            .mapNotNull { candidate ->
                val own = contexts.vectors[candidate] ?: return@mapNotNull null
                candidate to members.sumOf { NeuroTitleVectors.cosine(own, it) } / members.size
            }.filter { it.second >= near }
            .maxByOrNull { it.second }
            ?.first
    }
}
