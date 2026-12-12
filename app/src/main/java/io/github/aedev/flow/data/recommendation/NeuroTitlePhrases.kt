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

/** Search phrases handed out in order over the loads of one refresh: each is searched once. */
internal class TitlePhraseCursor(
    val phrases: List<String>,
) {
    private var next = 0

    fun take(): String? = phrases.getOrNull(next)?.also { next++ }
}

/**
 * Search phrases for a watch history (#907). Every run of two to five words inside a noun group of a
 * watched title is a candidate, and one that several watched titles share is an interest. Candidates
 * are taken greedily by (titles that hold it) x (its length), each title counting for one interest
 * only. The phrase is searched as titles write it, with the format most of its titles have ("review")
 * when there is one.
 */
internal class NeuroTitlePhrases(
    private val tokenizer: NeuroTokenizer,
) {
    private val rules = NeuroTitleRules.shared
    private val common: Map<String, Int> = NeuroSpecificity.words("en")

    fun queries(
        titles: List<NeuroContentStore.StoredTitle>,
        limit: Int,
    ): List<String> {
        val holders = LinkedHashMap<List<String>, MutableSet<Int>>()
        val surfaces = HashMap<List<String>, LinkedHashMap<String, Int>>()
        val keys = HashMap<String, String>()
        titles.forEachIndexed { index, title ->
            title.parts.forEach { part ->
                val words = part.words.split(' ').filter(String::isNotEmpty)
                val wordKeys = words.map { if (NeuroTitleText.hasDigit(it)) it else keys.getOrPut(it) { tokenizer.keyOf(it) } }
                for (length in MIN_WORDS..MAX_WORDS) {
                    for (start in 0..words.size - length) {
                        val run = wordKeys.subList(start, start + length)
                        if (run.sumOf(::weight) < MIN_WEIGHT || run.toSet().size < length) continue
                        val key = run.toList()
                        val written = words.subList(start, start + length).joinToString(" ")
                        holders.getOrPut(key) { LinkedHashSet() } += index
                        surfaces.getOrPut(key) { LinkedHashMap() }.merge(written, 1, Int::plus)
                    }
                }
            }
        }
        val used = BooleanArray(titles.size)
        val queries = ArrayList<String>()
        while (queries.size < limit) {
            val best = best(holders, used) ?: break
            val members = holders.getValue(best).filter { !used[it] }
            if (members.size < MIN_TITLES) break
            members.forEach { used[it] = true }
            val written = surfaces.getValue(best)
            val surface = written.entries.maxByOrNull { it.value }?.key ?: break
            val style = style(members.map { titles[it].formats })
            queries += if (style == null) surface else "$surface $style"
        }
        return queries
    }

    /** The run most unused titles hold, weighed by its length; of equal runs the longer, then the later in the alphabet. */
    private fun best(
        holders: Map<List<String>, Set<Int>>,
        used: BooleanArray,
    ): List<String>? {
        var best: List<String>? = null
        var bestScore = -1
        holders.forEach { (run, members) ->
            val score = members.count { !used[it] } * run.size
            val current = best
            if (current == null || score > bestScore || (score == bestScore && isAfter(run, current))) {
                best = run
                bestScore = score
            }
        }
        return best
    }

    private fun isAfter(
        run: List<String>,
        other: List<String>,
    ): Boolean {
        if (run.size != other.size) return run.size > other.size
        for (i in run.indices) {
            val order = compareCodePoints(run[i], other[i])
            if (order != 0) return order > 0
        }
        return false
    }

    /** The search word of the format more than half of the titles announce, or null. */
    private fun style(formats: List<List<String>>): String? {
        val counts = LinkedHashMap<String, Int>()
        formats.forEach { announced -> announced.forEach { if (it in rules.queryFormats) counts.merge(it, 1, Int::plus) } }
        val top = counts.entries.maxByOrNull { it.value } ?: return null
        if (top.value * 2 <= formats.size) return null
        return if (top.key == HOW_TO) HOW_TO_SEARCH else top.key
    }

    // A model number counts 1; a word counts by how rare it is in general English.
    private fun weight(key: String): Double {
        if (NeuroTitleText.hasDigit(key)) return 1.0
        val zipf = common[key] ?: return 1.0
        return minOf(
            1.0,
            maxOf(
                NeuroSpecificity.MIN_SPECIFICITY,
                (NeuroSpecificity.HIGH_ZIPF - zipf / ZIPF_SCALE) / (NeuroSpecificity.HIGH_ZIPF - NeuroSpecificity.LOW_ZIPF),
            ),
        )
    }

    // String order by code point, which a UTF-16 comparison gets wrong above the surrogates.
    private fun compareCodePoints(
        a: String,
        b: String,
    ): Int {
        val shared = minOf(a.length, b.length)
        for (i in 0 until shared) {
            if (a[i] != b[i]) return rank(a[i]) - rank(b[i])
        }
        return a.length - b.length
    }

    private fun rank(c: Char): Int =
        when {
            c.code < 0xD800 -> c.code
            c.code >= 0xE000 -> c.code - 0x800
            else -> c.code + 0x2000
        }

    companion object {
        private const val MIN_WORDS = 2
        private const val MAX_WORDS = 5
        private const val MIN_TITLES = 2

        /** Two words link when their specificity adds up to this. */
        private const val MIN_WEIGHT = 1.5
        private const val ZIPF_SCALE = 10.0
        private const val HOW_TO = "how-to"
        private const val HOW_TO_SEARCH = "how to"
    }
}
