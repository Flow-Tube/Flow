package io.github.aedev.flow.data.recommendation

import kotlin.math.exp
import kotlin.math.roundToInt

internal object GraphSeedSelector {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val MIN_LONG_WATCH_SECONDS = 180

    /** Minutes of watching at which a watch counts about two thirds as much as it ever can. */
    private const val WATCH_MINUTES_SCALE = 8.0

    /** What a video saved to a playlist counts for as a seed, against 1 for one watched in full. */
    internal const val SAVED_SEED_WEIGHT = 0.6

    private const val BEHIND_OTHERS = 0.99

    private val tokenizer by lazy { NeuroTokenizer() }

    // Every seed of one selection reads the same topic map; index it once, not once per title word.
    @Volatile
    private var baseIndex: Pair<Map<String, Double>, Map<String, Double>>? = null

    private fun byBase(topicScores: Map<String, Double>): Map<String, Double> {
        baseIndex?.let { (source, index) -> if (source === topicScores) return index }
        val index = HashMap<String, Double>(topicScores.size)
        topicScores.forEach { (key, score) -> index.putIfAbsent(NeuroScoring.stripDomainTag(key), score) }
        baseIndex = topicScores to index
        return index
    }

    fun select(
        candidates: List<GraphSeedInput>,
        maxSeeds: Int,
        now: Long = System.currentTimeMillis(),
        excludedChannelIds: Set<String> = emptySet(),
        maxPerCluster: Int = 2,
        topicScores: Map<String, Double> = emptyMap(),
        communityOf: ((String) -> String)? = null,
        communityMass: Map<String, Double> = emptyMap(),
        groupOf: ((GraphSeedInput) -> String)? = null,
        lastInGroup: Set<String> = emptySet(),
    ): List<String> {
        if (candidates.isEmpty() || maxSeeds <= 0) return emptyList()
        val scored =
            candidates
                .asSequence()
                .filter { it.isEligible(excludedChannelIds) }
                .map { seed ->
                    ScoredSeed(
                        id = seed.id,
                        // Mapping topic keys to interest COMMUNITIES makes the
                        // spread-first pick allocate one seed per major interest.
                        clusterKey = filedUnder(seed, topicScores, communityOf, groupOf),
                        weight = seed.score(now),
                    )
                }.filter { it.weight > 0.0 }
                .groupBy { it.id }
                .values
                .mapNotNull { seeds -> seeds.maxByOrNull { it.weight } }
                .map { SeedRank(it.id, it.clusterKey, it.weight) }
                .toList()
        val ranked = if (lastInGroup.isEmpty()) scored else behindTheirGroup(scored, lastInGroup)

        // A light interest gets fewer seeds than [maxPerCluster], so a burst of one new interest takes one
        // seed rather than half of them (#907). Interests with no known weight get one each.
        val presentMass = ranked.map { it.clusterKey }.distinct().sumOf { communityMass[it] ?: 0.0 }
        val spread =
            if (presentMass <= 0.0) {
                NeuroScoring.pickDiverseSeeds(ranked, maxSeeds, maxPerCluster)
            } else {
                NeuroScoring.pickDiverseSeeds(ranked, maxSeeds, maxPerCluster) { community ->
                    communityMass[community]?.let { mass -> (maxSeeds * mass / presentMass).roundToInt().coerceIn(1, maxPerCluster) } ?: 1
                }
            }
        if (groupOf == null || spread.size >= maxSeeds) return spread
        // The seeds no interest holds are one lot now, not a lot each: what the interests leave open is still theirs to fill.
        val unfiled = ranked.filter { it.clusterKey == NeuroSeedGroups.UNFILED && it.id !in spread }.sortedByDescending { it.weight }
        return spread + unfiled.take(maxSeeds - spread.size).map { it.id }
    }

    /** [seeds] with each of [last] weighing just under the lightest other seed of its group, so it is asked after them. */
    private fun behindTheirGroup(
        seeds: List<SeedRank>,
        last: Set<String>,
    ): List<SeedRank> {
        val lightest = seeds.filter { it.id !in last }.groupBy { it.clusterKey }.mapValues { (_, others) -> others.minOf { it.weight } }
        return seeds.map { seed ->
            val others = lightest[seed.clusterKey]
            if (seed.id in last && others != null) seed.copy(weight = minOf(seed.weight, others * BEHIND_OTHERS)) else seed
        }
    }

    /**
     * The interest [seed] counts for when seeds are spread: [groupOf]'s group where the interests were
     * learned from watched titles ([NeuroSeedGroups]), else the community of the title word the viewer knows best.
     */
    fun filedUnder(
        seed: GraphSeedInput,
        topicScores: Map<String, Double> = emptyMap(),
        communityOf: ((String) -> String)? = null,
        groupOf: ((GraphSeedInput) -> String)? = null,
    ): String {
        groupOf?.let { return it(seed) }
        val rawKey = clusterKey(seed.title, tokenizer, topicScores)
        return communityOf?.invoke(rawKey) ?: rawKey
    }

    /**
     * [select] over [candidates], skipping [cooledIds] (seeds used in the last few hours) unless too
     * few others qualify, with the last of [maxSeeds] given to a lasting interest none of the recent
     * picks covers ([selectLongTermSeed]) and none of [restingCommunities] is. A seed in [lastInGroup]
     * is asked only after the other seeds of its group.
     */
    fun selectWithLongTerm(
        candidates: List<GraphSeedInput>,
        maxSeeds: Int,
        longTermCandidates: List<GraphSeedInput>,
        communityMass: Map<String, Double>,
        communityOf: (String) -> String,
        now: Long = System.currentTimeMillis(),
        cooledIds: Set<String> = emptySet(),
        excludedChannelIds: Set<String> = emptySet(),
        topicScores: Map<String, Double> = emptyMap(),
        groupOf: ((GraphSeedInput) -> String)? = null,
        restingCommunities: Set<String> = emptySet(),
        lastInGroup: Set<String> = emptySet(),
    ): List<String> {
        fun pick(from: List<GraphSeedInput>) =
            select(
                from,
                maxSeeds,
                now,
                excludedChannelIds,
                topicScores = topicScores,
                communityOf = communityOf,
                communityMass = communityMass,
                groupOf = groupOf,
                lastInGroup = lastInGroup,
            )

        // Cooled seeds come back only when no other seed qualifies: half-watched history never does,
        // so a size check on the raw list let a refresh inside the cooldown pick no seed at all.
        val fresh = pick(candidates.filterNot { it.id in cooledIds })
        val recent = fresh.ifEmpty { pick(candidates) }
        if (longTermCandidates.isEmpty() || maxSeeds < 2) return recent
        val kept = recent.take(maxSeeds - 1)
        val covered = candidates.filter { it.id in kept }.mapTo(HashSet()) { filedUnder(it, topicScores, communityOf, groupOf) }
        val longTerm =
            selectLongTermSeed(
                candidates = longTermCandidates,
                coveredCommunities = covered + restingCommunities,
                communityMass = communityMass,
                communityOf = communityOf,
                excludedIds = cooledIds + kept,
                excludedChannelIds = excludedChannelIds,
                topicScores = topicScores,
                groupOf = groupOf,
                lastInGroup = lastInGroup,
            ) ?: return recent
        return kept + longTerm
    }

    /**
     * One seed for a lasting interest the recent seeds miss: the heaviest interest community not in
     * [coveredCommunities], drawn from likes, playlists and older watches. Age does not count against
     * it here, since being old is why these seeds are asked for.
     */
    fun selectLongTermSeed(
        candidates: List<GraphSeedInput>,
        coveredCommunities: Set<String>,
        communityMass: Map<String, Double>,
        communityOf: (String) -> String,
        excludedIds: Set<String> = emptySet(),
        excludedChannelIds: Set<String> = emptySet(),
        topicScores: Map<String, Double> = emptyMap(),
        groupOf: ((GraphSeedInput) -> String)? = null,
        lastInGroup: Set<String> = emptySet(),
    ): String? {
        if (candidates.isEmpty() || communityMass.isEmpty()) return null
        return candidates
            .asSequence()
            .filter { it.id !in excludedIds && it.isEligible(excludedChannelIds) }
            .mapNotNull { seed ->
                val community = filedUnder(seed, topicScores, communityOf, groupOf)
                val mass = communityMass[community] ?: return@mapNotNull null
                if (community in coveredCommunities) return@mapNotNull null
                Triple(seed.id, mass, if (seed.id in lastInGroup) -1.0 else seed.engagementWeight * seed.sourceWeight())
            }.maxWithOrNull(compareBy<Triple<String, Double, Double>> { it.second }.thenBy { it.third })
            ?.first
    }

    fun scoreSeed(
        seed: GraphSeedInput,
        now: Long = System.currentTimeMillis(),
    ): Double = seed.score(now)

    fun clusterKey(seed: GraphSeedInput): String = clusterKey(seed.title, tokenizer)

    private fun GraphSeedInput.isEligible(excludedChannelIds: Set<String>): Boolean {
        if (id.isBlank() || isShort) return false
        if (channelId.isNotBlank() && channelId in excludedChannelIds) return false
        if (source != GraphSeedSource.WATCH_HISTORY) return true

        return isRealWatch(durationSec.toLong(), percentWatched)
    }

    /** A watch that proves interest: most of the video, or a good part of a long one. */
    fun isRealWatch(
        durationSec: Long,
        percentWatched: Double,
    ): Boolean {
        val watchedSeconds = durationSec * (percentWatched / 100.0)
        return percentWatched >= 70.0 ||
            (percentWatched >= 35.0 && watchedSeconds >= MIN_LONG_WATCH_SECONDS)
    }

    private fun GraphSeedInput.score(now: Long): Double = engagement() * sourceWeight() * recencyWeight(timestamp, now)

    /**
     * A watch counts by how much of the video was seen and for how many minutes, half each, so a long
     * special watched in part weighs as much as a short clip watched in full (#907).
     */
    private fun GraphSeedInput.engagement(): Double {
        if (source != GraphSeedSource.WATCH_HISTORY || durationSec <= 0) return engagementWeight.coerceAtLeast(0.0)
        val completion = (percentWatched / 100.0).coerceIn(0.0, 1.0)
        val minutes = durationSec * completion / 60.0
        return 0.5 * completion + 0.5 * (1.0 - exp(-minutes / WATCH_MINUTES_SCALE))
    }

    private fun GraphSeedInput.sourceWeight(): Double =
        when (source) {
            GraphSeedSource.LIKED -> 1.4

            // A save the viewer has not watched is an intention, not a watch: it comes after any real watch as old.
            GraphSeedSource.PLAYLIST -> SAVED_SEED_WEIGHT

            GraphSeedSource.WATCH_HISTORY -> 1.0

            // Engine picks the viewer never touched: always below any real watch, like or save.
            GraphSeedSource.FEED -> 0.15
        }

    private fun recencyWeight(
        timestamp: Long,
        now: Long,
    ): Double {
        if (timestamp <= 0L) return 0.85
        val ageDays = ((now - timestamp).coerceAtLeast(0L) / DAY_MS).toInt()
        return when {
            ageDays <= 1 -> 1.0
            ageDays <= 7 -> 0.9
            ageDays <= 30 -> 0.75
            ageDays <= 90 -> 0.55
            else -> 0.4
        }
    }

    private fun clusterKey(
        title: String,
        tokenizer: NeuroTokenizer,
        topicScores: Map<String, Double> = emptyMap(),
    ): String {
        val tokens = tokenizer.tokenize(title)

        // Prefer the token the user's interest vector knows best — seeds then
        // cluster by INTEREST, not by whichever word happened to come first.
        if (topicScores.isNotEmpty()) {
            val best =
                tokens
                    .map { tokenizer.keyOf(it) }
                    .mapNotNull { lemma ->
                        val score =
                            topicScores[lemma] ?: byBase(topicScores)[lemma]
                        score?.let { lemma to it }
                    }.maxByOrNull { it.second }
            if (best != null && best.second >= 0.05) return best.first
        }

        for (token in tokens) {
            val lemma = tokenizer.keyOf(token)
            val category =
                NeuroTopicCatalog.TOPIC_CATEGORIES.firstOrNull { c ->
                    c.topics.any { tokenizer.keyOf(it) == lemma }
                }
            if (category != null) return "cat:${category.name}"
        }
        return tokens.firstOrNull()?.let { tokenizer.keyOf(it) } ?: "misc"
    }

    private data class ScoredSeed(
        val id: String,
        val clusterKey: String,
        val weight: Double,
    )
}
