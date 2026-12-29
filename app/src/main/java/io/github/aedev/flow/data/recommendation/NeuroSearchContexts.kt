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
 * An interest says what the viewer watches only beside what it was watched with: "fable" alone is a
 * story, a game or a model, and "pro max" is no phone until something says so. Each such interest
 * is searched with its context, and one that has none and is all everyday words is not searched.
 */
internal object NeuroSearchContexts {
    /** A context is a word or two: a longer one searches for itself. */
    private const val MAX_CONTEXT_WORDS = 2

    /** A word in this many watched titles is one the viewer keeps watching, whatever stood beside it. */
    const val WATCHED_OFTEN = 5

    /**
     * [said] is what goes out in the place of an interest, [unsaid] the interests that do not go
     * out, and [names] the searches of [said] for names that are no subject, strongest first.
     */
    class Searches(
        val said: Map<String, String>,
        val unsaid: Set<String>,
        val names: List<String>,
    ) {
        /** These searches without the ones that say a phrase of [phrases]: the interests they stood for do not go out. */
        fun without(phrases: Set<String>): Searches {
            val dropped = said.filterValues { it in phrases }.keys
            return if (dropped.isEmpty()) this else Searches(said - dropped, unsaid + dropped, names.filter { it !in phrases })
        }

        companion object {
            val NONE = Searches(emptyMap(), emptySet(), emptyList())
        }
    }

    /**
     * The searches of [groups]. An interest needs a context when it is one word, or a phrase of
     * [common] words only; it has one when it is among [subjects], or is a word that [named]
     * something. The context is the phrase of its group that holds it ("fable" reads "claude
     * fable"), else the interest beside its [parent], else beside the strongest other subject of
     * the group by [weights]. [picks] are searched as picked.
     */
    fun of(
        groups: List<List<String>>,
        weights: Map<String, Double>,
        picks: Set<String>,
        subjects: Set<String>,
        videos: Map<String, Int>,
        common: (String) -> Boolean,
        named: (String) -> Boolean,
        parent: (String) -> String?,
    ): Searches {
        val said = HashMap<String, String>()
        val unsaid = HashSet<String>()
        groups.forEach { group ->
            val strongest = group.sortedWith(compareByDescending<String> { weights[it] ?: 0.0 }.thenBy { it })
            group.forEach { key ->
                val words = key.split(' ')
                val plain = words.all(common)
                if (key in picks || (words.size > 1 && !plain)) return@forEach
                if (key !in subjects && (words.size > 1 || plain || !named(key))) return@forEach
                val phrase =
                    strongest.firstOrNull { other ->
                        other.length > key.length && " $other ".contains(" $key ") &&
                            (videos[other] ?: 0) >= NeuroTopicContexts.SHARED_VIDEOS
                    }
                val head = parent(key)
                val beside =
                    when {
                        head == null -> {
                            strongest.firstOrNull { other ->
                                other != key && other in subjects && other.count { it == ' ' } < MAX_CONTEXT_WORDS &&
                                    words.none { it in other.split(' ') }
                            }
                        }

                        // "OpenAI" under "AI" already says its parent.
                        key.startsWith(head) || key.endsWith(head) -> {
                            null
                        }

                        else -> {
                            head
                        }
                    }
                val search = phrase ?: beside?.let { "$key $it" }
                when {
                    search != null -> said[key] = search
                    plain -> unsaid += key
                }
            }
        }
        val names = said.keys.filter { it !in subjects }.sortedWith(compareByDescending<String> { weights[it] ?: 0.0 }.thenBy { it })
        return Searches(said, unsaid, names.map(said::getValue))
    }
}
