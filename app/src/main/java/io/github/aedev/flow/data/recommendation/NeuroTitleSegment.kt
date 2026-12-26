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

/** One stretch of a title as [NeuroTitleSegments] read it. */
internal class TitleStretch(
    var groups: MutableList<TitleGroup>,
    /** The stretch speaks to the viewer: it opens with "you" or "your". */
    val addressed: Boolean,
    val stripped: Int,
    val list: Boolean,
    val compares: Boolean,
    val clausal: Boolean,
)

/**
 * Reads one stretch of a title as noun groups with the relation that leads to each: the words between
 * the groups (by, for, of, in, with, vs, a verb) decide each group's role.
 */
internal class NeuroTitleSegments(
    private val rules: NeuroTitleRules,
    private val grammar: NeuroTitleGrammar,
) {
    private enum class Kind { GROUP, RELATION, VERB, CONJUNCTION, BOUNDARY, START }

    private class Item(
        val kind: Kind,
        val text: String = "",
        val words: List<String> = emptyList(),
    )

    fun read(
        segment: String,
        notes: TitleNotes,
    ): TitleStretch {
        val opening = grammar.mergePhrases(NeuroTitleText.tokens(segment, rules), notes)
        val addressed = opening.isNotEmpty() && opening[0] in rules.addressWords
        val lead = grammar.stripLead(opening, notes)
        val items = items(opening.subList(lead.start, opening.size), lead, notes)
        val kept = subjects(groups(items))
        val plus = items.count { it.kind == Kind.CONJUNCTION && it.text == "+" }
        return TitleStretch(
            groups = kept,
            addressed = addressed,
            stripped = lead.stripped,
            list = plus >= 2 || (plus == 1 && kept.all { group -> group.words.any(NeuroTitleText::hasDigit) }),
            compares = kept.any { it.role == NeuroTitleGrammar.VERSUS },
            clausal =
                lead.clausal ||
                    items.any { it.kind == Kind.VERB || (it.kind == Kind.BOUNDARY && (it.text == IS || it.text == CLAUSE)) },
        )
    }

    /** [tokens] as noun groups and the relation words, verbs and boundaries between them. */
    private fun items(
        tokens: List<String>,
        lead: TitleLead,
        notes: TitleNotes,
    ): List<Item> {
        val items = ArrayList<Item>()
        var group = ArrayList<String>()
        var groupsClosed = false
        // Inside "you can buy", "is getting": listed verbs are skipped.
        var clause = false
        // Right after a modal: whatever comes next is its verb.
        var verbNext = false
        var afterCopula = false
        var clauseVerb = -2

        fun close() {
            if (group.isEmpty()) return
            items += Item(Kind.GROUP, words = group)
            group = ArrayList()
            groupsClosed = true
        }

        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            val next = tokens.getOrElse(i + 1) { "" }
            val previous = if (group.isNotEmpty()) Kind.GROUP else items.lastOrNull()?.kind ?: Kind.START
            val seenGroup = group.isNotEmpty() || groupsClosed
            if (verbNext && !grammar.junk(token, notes)) {
                verbNext = false
                if (!grammar.startsNounOrClause(token)) {
                    i++
                    continue
                }
            }
            when {
                token == NeuroTitleText.BOUNDARY -> {
                    close()
                    items += Item(Kind.BOUNDARY, FORMAT)
                }

                token in rules.relativePronouns && seenGroup -> {
                    break
                }

                // "X is official and one will be ...": the rest is a second sentence.
                afterCopula && (token in rules.conj || token in rules.aux || token in rules.pron) -> {
                    break
                }

                token in rules.counters && grammar.isNum(next) -> {
                    close()
                    i++
                }

                grammar.isCounter(token) -> {
                    close()
                }

                NeuroTitleText.isYear(token) -> {
                    notes.year += token
                    close()
                }

                token.startsWith("$") -> {
                    close()
                }

                rules.rel[token] == NeuroTitleGrammar.VERSUS -> {
                    notes.format += NeuroTitleGrammar.VERSUS
                    close()
                    items += Item(Kind.RELATION, token)
                }

                grammar.formatOf(token) != null -> {
                    grammar.formatOf(token)?.let { notes.format += it }
                    close()
                    items += Item(Kind.BOUNDARY, FORMAT)
                }

                token in rules.pron || token in rules.wh -> {
                    close()
                    items += Item(Kind.BOUNDARY, CLAUSE)
                    clause = true
                }

                token in rules.aux -> {
                    close()
                    items += Item(Kind.BOUNDARY, if (token in rules.copula) IS else CLAUSE)
                    clause = true
                    verbNext = token in rules.modals
                    afterCopula = afterCopula || (token in rules.copula && seenGroup)
                }

                token in rules.verbAll && next == "by" -> {
                    close()
                    items += Item(Kind.VERB, token)
                }

                clause && token in rules.verbAll -> {
                    clauseVerb = i
                }

                // "stopped chasing", "keeps getting".
                clause && clauseVerb == i - 1 && token.endsWith("ing") && token.length > 4 -> {
                    Unit
                }

                grammar.junk(token, notes) -> {
                    // "just beat", "finally works": the adverb proves the verb.
                    if ((token in rules.adv || token.endsWith("ly")) && group.isNotEmpty() && next in rules.verbAll &&
                        next !in rules.verbIng
                    ) {
                        close()
                        items += Item(Kind.VERB, next)
                        i++
                    }
                }

                token in rules.det -> {
                    close()
                    items += Item(Kind.BOUNDARY, DET)
                }

                token in rules.rel -> {
                    close()
                    if (token == "to" && (next in rules.verbAll || next in rules.aux)) {
                        items += Item(Kind.BOUNDARY, CLAUSE)
                        i++
                    } else {
                        items += Item(Kind.RELATION, token)
                    }
                }

                token in rules.frame && (previous == Kind.RELATION || previous == Kind.BOUNDARY || previous == Kind.START) -> {
                    Unit
                }

                token in rules.conj -> {
                    close()
                    items += Item(Kind.CONJUNCTION, token)
                }

                group.isNotEmpty() && grammar.verbHere(token, next, lead, notes) -> {
                    close()
                    items += Item(Kind.VERB, token)
                }

                // "and gets teleported", "and installed".
                previous == Kind.CONJUNCTION &&
                    (
                        ((token in rules.verbPast || token in rules.verbIng) && token !in rules.ambiguous) ||
                            (lead.clausal && token in rules.verbAll)
                    ) -> {
                    clause = true
                    clauseVerb = i
                }

                clause && clauseVerb == i - 1 && token.endsWith("ed") && token.length > 4 -> {
                    clauseVerb = i
                }

                token in rules.time -> {
                    while (group.isNotEmpty() && grammar.isNum(group.last())) group.removeAt(group.lastIndex)
                }

                grammar.isNum(token) -> {
                    // A model number; after "vs" it stands for the model: "OnePlus 15 vs 13".
                    val last = items.lastOrNull()
                    val compared = last != null && last.kind == Kind.RELATION && rules.rel[last.text] == NeuroTitleGrammar.VERSUS
                    if ((group.isNotEmpty() || compared) && next !in rules.time) group += token
                }

                else -> {
                    group += token
                    clause = false
                }
            }
            i++
        }
        close()
        return items
    }

    /** Gives every noun group of [items] the role the word before it set. */
    private fun groups(items: List<Item>): List<TitleGroup> {
        val groups = ArrayList<TitleGroup>()
        var pending: String? = null
        var lastVerb: String? = null
        // A side remark ("after 10 years", "than expected") and whether it has named anything yet.
        var aside = false
        var asideNamed = true
        items.forEach { item ->
            when (item.kind) {
                Kind.GROUP -> {
                    var role = pending ?: NEXT
                    // "harder than cycling" compares two things; "than expected" does not.
                    if (role == THAN) role = if (item.words.size == 1 && item.words[0].endsWith("ed")) CONTEXT else NeuroTitleGrammar.VERSUS
                    groups += TitleGroup(item.words, role, if (pending == MAKER || pending == AGENT) lastVerb else null)
                    pending = null
                    lastVerb = null
                    asideNamed = true
                }

                Kind.RELATION -> {
                    var role = rules.rel.getValue(item.text)
                    if (item.text == "by" && lastVerb != null && lastVerb !in rules.make) role = AGENT
                    // What hangs off a side remark stays one; a side remark that named nothing is over, unless "of" carries it on.
                    if (aside && !asideNamed && item.text != "of") aside = false
                    if ((role == CONTEXT || role == THAN) && !aside) {
                        aside = true
                        asideNamed = false
                        pending = role
                    } else {
                        pending = if (aside) CONTEXT else role
                    }
                }

                Kind.VERB -> {
                    lastVerb = item.text
                    pending = OBJECT
                    aside = false
                }

                Kind.CONJUNCTION -> {
                    pending = pending ?: AND
                    aside = false
                }

                else -> {
                    if (item.text == DET) {
                        // "is the perfect laptop": a noun follows.
                        pending = if (pending == IS) IS_A else pending ?: NEXT
                    } else {
                        aside = aside && item.text == FORMAT
                        if (pending == null) pending = if (item.text == IS) IS else NEXT
                    }
                }
            }
        }
        return groups
    }

    /** Drops the groups that are not a subject and names the first of the rest the subject. */
    private fun subjects(groups: List<TitleGroup>): MutableList<TitleGroup> {
        val kept = ArrayList<TitleGroup>()
        groups.forEachIndexed { index, group ->
            val following = groups.getOrNull(index + 1)
            val words = group.words
            when {
                // A quantity or "the heart of" is not the subject: "millions of smartphones" is about smartphones.
                following != null && following.role == WHOLE &&
                    words.all { it in rules.quant || it in rules.lightOf || grammar.isNum(it) } -> {
                    following.role = group.role
                }

                // "truth", "harsh truth", "big problem".
                words.all { it in rules.light } || (words.last() in rules.light && words.size <= 2 && index == 0 && groups.size > 1) -> {
                    Unit
                }

                // "is unstoppable", "is fast": what the title says about the subject, not a subject.
                group.role == IS && words.size <= 2 -> {
                    Unit
                }

                else -> {
                    kept += group
                }
            }
        }
        kept.firstOrNull()?.role = SUBJECT
        return kept
    }

    companion object {
        const val SUBJECT = "subject"
        const val OBJECT = "object"
        const val AGENT = "agent"
        const val MAKER = "maker"
        const val WHOLE = "whole"
        const val CONTEXT = "context"
        const val THAN = "than"
        const val NEXT = "next"
        const val AND = "and"
        const val IS = "is"
        const val IS_A = "is a"
        private const val CLAUSE = "clause"
        private const val FORMAT = "format"
        private const val DET = "det"
    }
}
