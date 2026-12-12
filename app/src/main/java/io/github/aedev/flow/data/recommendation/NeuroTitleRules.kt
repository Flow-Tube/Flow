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
 * The word lists [NeuroTitleReader] reads English titles by, from `resources/neuro/title/rules.txt`:
 * one `[name]` block per list, one entry per line, maps as `key=value`. They live in a data file so
 * Flow Desktop can read the same ones. Read once per process.
 */
internal class NeuroTitleRules private constructor(
    private val blocks: Map<String, List<String>>,
) {
    val det = set("det")
    val pron = set("pron")

    /** Auxiliaries, with the contractions the key spec already lists. */
    val aux: Set<String> = set("aux") + NeuroKeySpec.CONTRACTIONS
    val wh = set("wh")
    val adv = set("adv")
    val hype = set("hype")
    val light = set("light")
    val quant = set("quant")
    val time = set("time")
    val articles = set("articles")
    val subjectPron = set("subject-pron")
    val aspects = set("aspects")
    val productFormats = set("product-formats")
    val capsNames = set("caps-names")
    val modals = set("modals")
    val inverters = set("inverters")
    val copula = set("copula")
    val interj = set("interj")
    val comparative = set("comparative")
    val lightOf = set("light-of")
    val pointers = set("pointers")
    val imperative = set("imperative")
    val notAdverb = set("not-adverb")
    val notSuperlative = set("not-superlative")
    val edAdjectives = set("ed-adjectives")
    val numWords = set("numwords")
    val conj = set("conj")
    val verbBases = set("verb-bases")
    val verbAll = set("verb-all")
    val verbS = set("verb-s")
    val verbPast = set("verb-past")
    val verbIng = set("verb-ing")
    val ambiguous = set("ambiguous")

    /** Verb forms that are verbs wherever they stand. */
    val verbActive: Set<String> = (verbS + verbPast) - ambiguous
    val make = set("make")
    val frame = set("frame")
    val idioms = set("idioms")
    val counters = set("counters")
    val noSingular = set("no-singular")
    val heads = set("heads")
    val premodifiers = list("premodifiers")
    val apostrophes: Set<Int> = list("apostrophes").mapTo(HashSet()) { it.removePrefix("U+").toInt(16) }
    val abbreviations = list("abbreviations")
    val counterPrefixes = list("counter-prefixes")
    val media = list("media")
    val relativePronouns = set("relative-pronouns")
    val negations = set("negations")
    val intentWords = set("intent-words")
    val imperativeObjects = set("imperative-objects")
    val objectPronouns = set("object-pronouns")
    val questionLeads = set("question-leads")
    val addressWords = set("address-words")
    val anyLanguage = set("any-language")
    val queryFormats = list("query-formats")

    /** Relation word to the role of the noun group after it. */
    val rel = map("rel")
    val relRoles: Set<String> = rel.values.toSet()

    /** Phrase to the format it announces. */
    val formatPhrases = map("format-phrases")

    /** First words of every phrase [NeuroTitleReader] joins into one token, so a scan only looks ahead from them. */
    val phraseFirst: Set<String> =
        (formatPhrases.keys + idioms).mapTo(HashSet()) { it.substringBefore(' ') } + NeuroKeySpec.EXPRESSION_FIRST_WORDS

    /** The longest such phrase in words. */
    val phraseMax: Int =
        maxOf((formatPhrases.keys + idioms).maxOf { it.count { c -> c == ' ' } }, NeuroKeySpec.LONGEST_EXPRESSION_WORDS - 1) + 1

    private fun list(name: String): List<String> = blocks[name] ?: error("rules.txt has no [$name]")

    private fun set(name: String): Set<String> = list(name).toHashSet()

    private fun map(name: String): Map<String, String> = list(name).associate { it.substringBefore('=') to it.substringAfter('=') }

    companion object {
        val shared: NeuroTitleRules by lazy { NeuroTitleRules(read()) }

        private fun read(): Map<String, List<String>> {
            val stream = NeuroTitleRules::class.java.getResourceAsStream("/neuro/title/rules.txt") ?: return emptyMap()
            val blocks = LinkedHashMap<String, MutableList<String>>()
            var current: MutableList<String>? = null
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    when {
                        line.isBlank() || line.startsWith("#") -> Unit
                        line.startsWith("[") -> current = blocks.getOrPut(line.substring(1, line.length - 1)) { ArrayList() }
                        else -> current?.add(line)
                    }
                }
            }
            return blocks
        }
    }
}
