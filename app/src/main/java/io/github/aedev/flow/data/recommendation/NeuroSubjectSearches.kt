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

/** What Home searches once the interests were learned again from the watch history (#907). */
internal object NeuroSubjectSearches {
    /**
     * The subjects as search texts, strongest first and written as titles write them; null while
     * there are none. A subject goes out as [searches] say it, the names they hold go out after the
     * subjects, and a subject that holds a channel's name of [channels] does not go out, nor one
     * of [unsearched].
     */
    fun texts(
        lexicon: SubjectLexicon?,
        forms: Map<String, DisplayForm>,
        searches: NeuroSearchContexts.Searches = NeuroSearchContexts.Searches.NONE,
        channels: Set<String> = emptySet(),
        unsearched: Set<String> = emptySet(),
    ): List<String>? =
        lexicon
            ?.interests
            ?.map { it.key }
            ?.filter { it !in searches.unsaid && it !in unsearched && !names(it, channels) }
            ?.map { searches.said[it] ?: it }
            ?.plus(searches.names)
            ?.map { NeuroDisplayForms.searchText(forms, it) }
            ?.distinct()

    /**
     * [query] as it may be searched. One word alone is searched only when the viewer picked it or
     * watched it as a subject of its own; otherwise the subject that holds it is searched in its
     * place, and a word no watched subject holds is not searched at all: "elite" of "elite gen"
     * names a TV series and a space game. A search that says too little alone goes out as
     * [searches] say it, or not at all ([NeuroSearchContexts]), and one that holds a channel's name
     * of [channels] does not go out: what the channel makes is searched ([NeuroChannelInterests]).
     */
    fun alone(
        query: DiscoveryQuery,
        subjects: SubjectLexicon,
        pickKeys: Set<String>,
        searches: NeuroSearchContexts.Searches = NeuroSearchContexts.Searches.NONE,
        channels: Set<String> = emptySet(),
    ): DiscoveryQuery? {
        val word = NeuroScoring.stripDomainTag(query.query)
        if (names(word, channels)) return null
        if (word in searches.unsaid) return null
        searches.said[word]?.let { return query.copy(query = it) }
        if (' ' in word || word in subjects.words || word in pickKeys) return query
        return subjects.phraseHolding(word)?.let { query.copy(query = it) }
    }

    /**
     * The viewer's picks as [alone] meets them: under their keys, the way a group's search is
     * written, and as typed, the way a pick's own search is. Read by key only, a pick went out or
     * not by its spelling: "Astronomy" is keyed "astronomi" and was dropped, a pick of two words went out.
     */
    fun pickWords(
        picks: Set<String>,
        tokenizer: NeuroTokenizer,
    ): Set<String> = picks.flatMapTo(HashSet()) { pick -> tokenizer.keysOf(pick) + pick.trim() }

    private fun names(
        text: String,
        channels: Set<String>,
    ): Boolean = channels.any { " $text ".contains(" $it ") }
}
