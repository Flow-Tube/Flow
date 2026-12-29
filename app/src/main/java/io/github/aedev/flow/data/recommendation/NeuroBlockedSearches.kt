/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

/**
 * The viewer's blocked topics as a search is checked against them: by whole words, in the spelling
 * typed or in the one titles are keyed by. A block read inside other words hid searches the viewer
 * never blocked: "tin" took "tiny house", "car" took "scarf pattern".
 */
internal class NeuroBlockedSearches(
    blocked: Set<String>,
    private val tokenizer: NeuroTokenizer,
) {
    private val said: Set<String> =
        blocked
            .flatMapTo(HashSet()) { topic ->
                val words = wordsOf(topic)
                // Signs are all that tell "c++" from the letter: such a block is read as typed only.
                if (words.singleOrNull()?.length == 1 && typed(topic).trim() != words.single()) listOf(typed(topic)) else readings(topic)
            }.filterTo(HashSet()) { it.isNotBlank() }

    /** Whether [search] says one of the blocked topics. */
    fun hides(search: String): Boolean = said.isNotEmpty() && readings(search).any { text -> said.any(text::contains) }

    private fun readings(text: String): List<String> {
        val words = wordsOf(text)
        return listOf(typed(text), " ${words.joinToString(" ")} ", " ${words.joinToString(" ", transform = tokenizer::keyOf)} ")
    }

    private fun typed(text: String): String = " ${tokenizer.fold(text).lowercase().trim().replace(Spaces, " ")} "

    private fun wordsOf(text: String): List<String> =
        tokenizer
            .fold(text)
            .lowercase()
            .split(NotAWord)
            .filter { it.isNotEmpty() }

    private companion object {
        val NotAWord = Regex("[^\\p{L}\\p{N}]+")
        val Spaces = Regex("\\s+")
    }
}
