/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

/**
 * What title reading knows that names a group better than its strongest words (#907): the
 * [subjects] it found in the watch history, how many [watched] videos held each interest, and the
 * viewer's picks by key ([pickLabels]), with the pick a group was watched closest to ([pickOver]).
 * None while the interests were not learned from the history.
 */
internal class InterestGroupNaming(
    val subjects: Set<String>,
    val watched: Map<String, Int>,
    private val pickLabels: Map<String, String>,
    private val pickOver: (List<String>) -> String? = { null },
    /** Words only ever watched inside a phrase, with the phrase most videos used: "tools" to "open source tools". */
    private val bound: Map<String, String> = emptyMap(),
    /** Keys that are a watched channel's name: the channel is listed with the channels, not here. */
    private val channels: Set<String> = emptySet(),
    /** Phrases one watched title wrote that nothing else bears out: one title's wording is no interest yet. */
    private val unwitnessed: Set<String> = emptySet(),
) {
    /** [key] as titles spell it; a phrase no title taught as a whole is spelled word by word. */
    fun label(
        forms: Map<String, DisplayForm>,
        key: String,
    ): String = forms[key]?.form ?: key.split(' ').joinToString(" ") { NeuroDisplayForms.label(forms, it) }

    /**
     * [groups] with every word of [bound] listed as the phrase it was watched in, once: the word
     * alone could be a builder's tools or a developer's. A channel's name is not listed at all,
     * nor is a phrase only one watched title bears out. A group left with nothing is dropped.
     */
    fun <T> inPhrases(groups: List<Pair<T, List<String>>>): List<Pair<T, List<String>>> {
        val hidden = channels + unwitnessed
        val listed = groups.flatMapTo(HashSet()) { (_, members) -> members.filter { it !in bound && it !in hidden } }
        return groups.mapNotNull { (group, members) ->
            val shown =
                members.filter { it !in hidden }.mapNotNull { key ->
                    bound[key]?.let { phrase -> phrase.takeIf { it !in hidden && listed.add(it) } } ?: key.takeIf { it !in bound }
                }
            if (shown.isEmpty()) null else group to shown
        }
    }

    /** A group's [members] with the first [names] of them naming it. */
    class Ordered(
        val members: List<String>,
        val names: Int,
    )

    /**
     * [members], strongest first, with the ones that name the group in front: subjects before other
     * phrases before single words. A word a phrase of the group holds gives that phrase its place
     * ("Fable" beside "Claude Fable"), a phrase steps back when it repeats a word already named
     * ("Bunny 60fps" after "Buck Bunny"), and what is not a subject names a group only from
     * [NAMING_VIDEOS] watched videos, unless nothing else does. A word is not listed beside a
     * phrase of the group that holds it and that the viewer keeps watching: alone it says less.
     */
    fun ordered(
        members: List<String>,
        names: (String) -> Boolean,
    ): Ordered {
        val ranked = members.withIndex().sortedWith(compareBy({ rank(it.value) }, { it.index })).map { it.value }
        val phrases = ranked.filter { ' ' in it }
        val named = LinkedHashSet<String>()
        val namedWords = HashSet<String>()
        for (key in ranked) {
            if (named.size >= MAX_NAMES) break
            if (!names(key) || !isSeen(key)) continue
            val name = if (' ' in key) key else phrases.firstOrNull { key in it.split(' ') && names(it) && isSeen(it) } ?: key
            if (name in named) continue
            val words = name.split(' ')
            if (' ' in name && name !in subjects && words.any { it in namedWords }) continue
            named += name
            namedWords += words
        }
        val said = phrases.filter(::isSeen).flatMapTo(HashSet()) { it.split(' ') }
        return Ordered(named.toList() + ranked.filter { it !in named && (' ' in it || it !in said) }, named.size.coerceAtLeast(1))
    }

    /** The heading a group sits under: the strongest pick among its [topics], else the pick they were watched closest to. */
    fun pickOf(
        topics: List<String>,
        weight: (String) -> Double,
    ): String? = (topics.filter { it in pickLabels }.maxByOrNull(weight) ?: pickOver(topics))?.let(pickLabels::get)

    private fun isSeen(key: String): Boolean = key in subjects || (watched[key] ?: 0) >= NAMING_VIDEOS

    private fun rank(key: String): Int =
        when {
            key in subjects -> 0
            ' ' in key -> 1
            else -> 2
        }

    /**
     * The first name of each group of [groups], as [inPhrases] and [ordered] give it; a group that
     * would list nothing has none. Home's chips are named with it, so a chip reads as its group does.
     */
    fun <T> firstNames(
        groups: List<Pair<T, List<String>>>,
        names: (String) -> Boolean,
    ): Map<T, String> = inPhrases(groups).associate { (group, shown) -> group to ordered(shown, names).members.first() }

    companion object {
        /** The most names a group is called by. */
        const val MAX_NAMES = 3

        /** Below this a word every subject uses ("buy", "year") is no interest to list. */
        const val MEMBER_MIN_SPECIFICITY = 0.3
        private const val NAMING_VIDEOS = 2
    }
}
