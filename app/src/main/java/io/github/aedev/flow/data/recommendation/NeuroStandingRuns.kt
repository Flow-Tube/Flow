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

import java.text.Normalizer

/**
 * The keys a title writes as words that stand together (#907). Title reading joins the words of a
 * noun group it found apart: "The World's Best Sandwich" reads "world sandwich", which no title
 * wrote and no viewer would say. Such a key is no phrase to learn or to list. A number alone may
 * sit between two words: "iPhone 17 Pro" writes "iphone pro".
 */
internal object NeuroStandingRuns {
    private val Whitespace = Regex("\\s+")

    fun of(
        title: String,
        tokenizer: NeuroTokenizer,
    ): Set<String> {
        val pieces =
            Normalizer
                .normalize(title, Normalizer.Form.NFKC)
                .split(Whitespace)
                .map { piece -> piece.trim { !NeuroText.isWordChar(it) }.removeSuffix("'s").removeSuffix("’s") }
        val words = ArrayList<String>()
        val pieceOf = ArrayList<Int>()
        val number = BooleanArray(pieces.size)
        pieces.forEachIndexed { index, piece ->
            val keys = tokenizer.tokenize(piece)
            number[index] = keys.isEmpty() && piece.any(Char::isDigit) && piece.none(Char::isLetter)
            keys.forEach {
                words += it
                pieceOf += index
            }
        }
        val runs = HashSet<String>()
        for (from in words.indices) {
            for (to in from + 2..minOf(words.size, from + NeuroKeySpec.MAX_RUN_WORDS)) {
                if ((pieceOf[to - 2] + 1 until pieceOf[to - 1]).any { !number[it] }) break
                runs += words.subList(from, to).joinToString(" ")
            }
        }
        return runs
    }
}
