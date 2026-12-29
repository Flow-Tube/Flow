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
 * Searching by watched titles (#907), used only while it is switched on in Diagnostics: reads the
 * title of an opened video for [NeuroContentStore], and turns the titles kept there into the search
 * phrases that take the place of two learned words put together. Callers hold the brain lock.
 */
internal class NeuroTitleSearches(
    private val tokenizer: NeuroTokenizer,
    private val contentStore: NeuroContentStore,
) {
    private val reader by lazy { NeuroTitleReader(tokenizer) }
    private val phrases by lazy { NeuroTitlePhrases(tokenizer) }

    private var builtAt = -1
    private var built: List<String> = emptyList()
    private var cursor: TitlePhraseCursor? = null
    private var builtFrom: List<String>? = null

    /** [title] as the content store keeps it, or null when the rules find no subject in it. */
    fun stored(title: String): NeuroContentStore.StoredTitle? {
        val reading = reader.read(title)
        if (reading.groups.isEmpty()) return null
        return NeuroContentStore.StoredTitle(
            parts = reading.groups.map { NeuroContentStore.StoredPart(it.role, it.text) },
            formats = reading.facets.format.toList(),
        )
    }

    /**
     * The phrases this load may search. A [refresh] starts over, with the phrases no recent search
     * resembles first ([NeuroScoring.rotateQueries]); a load-more goes on where the last load stopped.
     */
    fun cursor(
        refresh: Boolean,
        recentQueryTokens: List<Set<String>>,
        subjects: List<String>? = null,
    ): TitlePhraseCursor {
        val revision = contentStore.revision
        val rebuilt = revision != builtAt || subjects != builtFrom
        if (rebuilt) {
            // Once the interests were learned again from the history, its subjects are the phrases.
            built = subjects?.take(MAX_PHRASES) ?: phrases.queries(contentStore.titles(), MAX_PHRASES)
            builtAt = revision
            builtFrom = subjects
        }
        cursor?.takeIf { !refresh && !rebuilt }?.let { return it }
        val fresh = NeuroScoring.rotateQueries(built, recentQueryTokens) { tokenizer.tokenize(it).toSet() }
        return TitlePhraseCursor(fresh + built.filterNot { it in fresh }).also { cursor = it }
    }

    companion object {
        /** Enough for a refresh and its load-mores; fewer come back when fewer are shared by two titles. */
        private const val MAX_PHRASES = 30
    }
}
