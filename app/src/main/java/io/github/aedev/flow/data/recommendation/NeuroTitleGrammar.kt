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

/** What one reading of a title sets aside while it looks for the subject. */
internal class TitleNotes(
    /** A film, show or song title is a name: "Absolute Justice" keeps "absolute". */
    val nameMode: Boolean,
) {
    val format = LinkedHashSet<String>()
    val year = LinkedHashSet<String>()
    val intent = LinkedHashSet<String>()
    val action = LinkedHashSet<String>()
}

/** A noun group of a title, with the role the word before it gave it. */
internal class TitleGroup(
    var words: List<String>,
    var role: String,
    val verb: String?,
)

/** The frame a stretch opens with: where its subject starts and what the frame told about the stretch. */
internal class TitleLead(
    val start: Int,
    val inverted: Boolean,
    val stripped: Int,
    val wh: Boolean,
    val clausal: Boolean,
)

/**
 * Word-level rules of [NeuroTitleReader]: which words carry tone and not subject, which stand for a
 * verb, and which open a title before its subject ("Why I can't wait for", "The best", "I tested every").
 */
internal class NeuroTitleGrammar(
    private val rules: NeuroTitleRules,
    private val tokenizer: NeuroTokenizer,
    private val common: Map<String, Int>,
) {
    /** Words that carry tone, not subject: hype, adverbs, comparatives, superlatives, "5x", "100%". */
    fun junk(
        token: String,
        notes: TitleNotes,
    ): Boolean {
        if ((token in rules.hype && !notes.nameMode) || token in rules.adv || token in rules.interj || token in rules.comparative ||
            NeuroTitleText.isMultiplier(token)
        ) {
            return true
        }
        if (token.length > 5 && token.endsWith("ly") && token !in rules.notAdverb) return true
        return token.length > 5 && token.endsWith("est") && token !in rules.notSuperlative
    }

    fun isNum(token: String): Boolean = NeuroTitleText.isNumber(token) || token in rules.numWords

    fun isCounter(token: String): Boolean = NeuroTitleText.isCounter(token, rules.counterPrefixes)

    /** The format [token] announces, by itself or by its lemma. */
    fun formatOf(token: String): String? = NeuroFormats.formatOf(token) ?: NeuroFormats.formatOf(tokenizer.normalizeLemma(token))

    fun isCommon(word: String): Boolean = word in common

    /**
     * Joins the fixed phrases of [tokens] into one token each. A format phrase ("first look", "how to")
     * goes to [notes] and leaves a boundary; an expression or an idiom ("open source") stays as one word.
     */
    fun mergePhrases(
        tokens: List<String>,
        notes: TitleNotes,
    ): ArrayList<String> {
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            var taken = 0
            if (tokens[i] in rules.phraseFirst) {
                var length = minOf(rules.phraseMax, tokens.size - i)
                while (length > 0 && taken == 0) {
                    val phrase = if (length == 1) tokens[i] else tokens.subList(i, i + length).joinToString(" ")
                    val format = rules.formatPhrases[phrase]
                    val expression = if (length > 1) NeuroKeySpec.EXPRESSIONS[phrase] else null
                    when {
                        format != null -> {
                            notes.format += format
                            out += NeuroTitleText.BOUNDARY
                            taken = length
                        }

                        expression != null -> {
                            out += expression
                            taken = length
                        }

                        phrase in rules.idioms -> {
                            out += phrase
                            taken = length
                        }
                    }
                    length--
                }
            }
            if (taken == 0) {
                out += tokens[i]
                i++
            } else {
                i += taken
            }
        }
        return out
    }

    /** Takes the frame [tokens] open with off the front. */
    fun stripLead(
        tokens: List<String>,
        notes: TitleNotes,
    ): TitleLead {
        var inverted = false
        var whLead = false
        var clausal = false
        var copula = false
        var openingQuestion = false
        var afterHow = false
        // A listed verb may follow: after a pronoun, an auxiliary or a question word.
        var verbOk = false
        // Right after "I", "we", "they": whatever follows is the verb, listed or not.
        var anyVerb = false
        var prevVerb = false
        var at = 0
        while (at < tokens.size) {
            val token = tokens[at]
            val next = tokens.getOrElse(at + 1) { "" }
            val first = at == 0
            var wasVerb = false
            if (anyVerb && !junk(token, notes)) {
                anyVerb = false
                if (!startsNounOrClause(token)) {
                    prevVerb = true
                    clausal = true
                    at++
                    continue
                }
            }
            when {
                token in rules.wh -> {
                    if (token == "how" && next == "to") notes.format += "how-to"
                    verbOk = true
                    whLead = whLead || token in rules.questionLeads
                }

                token in rules.subjectPron -> {
                    verbOk = true
                    anyVerb = true
                }

                token in rules.pron -> {
                    verbOk = true
                }

                token in rules.aux -> {
                    if ((first || openingQuestion) && token in rules.inverters) inverted = true
                    verbOk = true
                    copula = copula || (token in rules.copula && !first)
                }

                // "it's fast", "this is crazy": nothing but a verdict.
                copula && at == tokens.size - 1 && isCommon(token) -> {
                    Unit
                }

                verbOk && (token in rules.verbAll || (token == "to" && (next in rules.verbAll || next in rules.aux))) -> {
                    wasVerb = true
                }

                // "hard to", "going to" after an auxiliary; "how powerful are".
                verbOk && token !in rules.rel && token !in rules.det && (next == "to" || (afterHow && next in rules.aux)) -> {
                    Unit
                }

                verbOk && token in rules.negations -> {
                    Unit
                }

                // "help liking", "avoid buying".
                prevVerb && token.endsWith("ing") && token.length > 4 -> {
                    wasVerb = true
                }

                token in rules.imperative || token in rules.frame -> {
                    verbOk = true
                    wasVerb = true
                }

                token in rules.verbBases && (next in rules.det || junk(next, notes) || isNum(next)) -> {
                    verbOk = true
                    wasVerb = true
                }

                // "Draw this", "Spark your": an unlisted imperative.
                first && next in rules.imperativeObjects && tokens.getOrElse(at + 2) { "" } !in rules.time && token !in rules.det &&
                    token !in rules.rel && !junk(token, notes) -> {
                    verbOk = true
                    wasVerb = true
                }

                token.endsWith("ing") && token.length > 5 && next in rules.det && token !in rules.frame -> {
                    notes.action += token
                }

                junk(token, notes) || (token in rules.quant && (junk(next, notes) || next == "of" || isNum(next))) -> {
                    if (token in rules.intentWords) notes.intent += token
                }

                token == NeuroTitleText.BOUNDARY -> {
                    // "how to grow": the next word is the verb.
                    if ("how-to" in notes.format) {
                        verbOk = true
                        anyVerb = true
                    }
                }

                token in rules.det || token in rules.conj || token in rules.time -> {
                    Unit
                }

                token in rules.rel && rules.rel[token] != VERSUS -> {
                    Unit
                }

                isNum(token) && !NeuroTitleText.isYear(token) -> {
                    Unit
                }

                (token in rules.counters && isNum(next)) || isCounter(token) -> {
                    Unit
                }

                else -> {
                    break
                }
            }
            clausal = clausal || token in rules.pron || token in rules.aux || wasVerb
            openingQuestion = (first || openingQuestion) && token in rules.wh
            afterHow = token == "how"
            prevVerb = wasVerb
            at++
        }
        return TitleLead(at, inverted, at, whLead, clausal)
    }

    /** A word that cannot be the verb after "I" or a modal: it starts a noun group or a clause of its own. */
    fun startsNounOrClause(token: String): Boolean =
        token in rules.aux || token in rules.det || token in rules.rel || token in rules.pron || token in rules.wh || isNum(token) ||
            token == NeuroTitleText.BOUNDARY

    /** Is [token], standing after a noun group and before [next], the verb of the title? */
    fun verbHere(
        token: String,
        next: String,
        lead: TitleLead,
        notes: TitleNotes,
    ): Boolean {
        if (token in rules.verbActive) return true
        val article = next in rules.articles
        val pointing = article || next in rules.pointers
        // "pick any", "save this", "build me".
        if (token in rules.verbBases && pointing) return true
        // "begs me", "tells you".
        if (token.endsWith("s") && token.length > 3 && next in rules.objectPronouns) return true
        val inflected = token in rules.verbS || token in rules.verbPast
        // "needs a", "runs faster".
        if (inflected && (article || junk(next, notes))) return true
        // "Can Windows XP run Stardew Valley?"
        if (lead.inverted && token in rules.verbAll) return true
        // "How RAM works", "Why Steam changed Linux".
        if (lead.wh && inflected) return true
        // "cracked the", "promised this".
        if (token.length > 4 && token.endsWith("ed") && pointing && token !in rules.edAdjectives) return true
        // "defends its", "spreads globally".
        if (token.length > 4 && token.endsWith("s") && !endsLikeNoun(token) && !isCommon(token) &&
            (article || (next.length > 5 && next.endsWith("ly")))
        ) {
            return true
        }
        // "living 180 days".
        return token.endsWith("ing") && token.length > 5 && isNum(next)
    }

    private fun endsLikeNoun(token: String): Boolean = token.endsWith("ss") || token.endsWith("us") || token.endsWith("is")

    companion object {
        const val VERSUS = "versus"
    }
}
