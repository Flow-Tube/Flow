package io.github.aedev.flow.ui.screens.settings.taste

import io.github.aedev.flow.data.recommendation.DisplayForm
import io.github.aedev.flow.data.recommendation.InterestGroupNaming
import io.github.aedev.flow.data.recommendation.NeuroClusters
import io.github.aedev.flow.data.recommendation.NeuroDisplayForms
import io.github.aedev.flow.data.recommendation.NeuroScoring
import io.github.aedev.flow.data.recommendation.UserBrain

private const val TASTE_MIN_SPECIFICITY = InterestGroupNaming.MEMBER_MIN_SPECIFICITY

/** How often the viewer watched, liked or searched [key]: the evidence behind a topic. */
internal fun evidenceOf(
    brain: UserBrain,
    key: String,
): Int = brain.topicEvidence[key]?.let { it.watchSignals + it.explicitSignals } ?: 0

/**
 * The interests Your taste lists as learned: the strongest unblocked topics that are not the
 * viewer's picks, each relative to the strongest of them, labelled as titles write them. Picks sit
 * apart ([tastePicks]): drawn beside learned topics they made every bar look full (#907).
 */
internal fun tasteTopics(
    brain: UserBrain,
    count: Int,
    pickKeys: Set<String>,
    specificity: (String) -> Double = { 1.0 },
): List<TasteTopic> {
    // A word every subject uses ("buy", "year") is no interest to show, however often titles had it (#907).
    val learned =
        brain.interests.topics.entries
            .filter { it.value > 0.0 && it.key !in brain.blockedTopics && NeuroScoring.stripDomainTag(it.key) !in pickKeys }
            .filter { specificity(it.key) >= TASTE_MIN_SPECIFICITY }
            .sortedByDescending { it.value }
            .take(count)
    val strongest = learned.firstOrNull()?.value?.takeIf { it > 0.0 } ?: 1.0
    return learned.map { (key, value) ->
        TasteTopic(
            key,
            NeuroDisplayForms.label(brain.displayForms, key),
            (value / strongest).toFloat(),
            preferred = false,
            evidence = evidenceOf(brain, key),
        )
    }
}

/**
 * The viewer's picks as they chose them, the ones they watch most first. [picks] maps each to its
 * keys, and [watched] counts the watched videos that held a key, as the groups count them: the
 * engine keeps its own record under a video's strongest topics only, which a pick is seldom among.
 */
internal fun tastePicks(
    brain: UserBrain,
    picks: Map<String, List<String>>,
    watched: Map<String, Int> = emptyMap(),
    isBlocked: (String) -> Boolean = { false },
): List<TasteTopic> =
    picks
        .map { (label, keys) ->
            // A pick stored before spellings were kept is all lower case; titles spell that one.
            val shown =
                if (label.any(Char::isUpperCase)) {
                    label
                } else {
                    keys.singleOrNull()?.let { NeuroDisplayForms.label(brain.displayForms, it) }
                        ?: label
                }
            val evidence = keys.maxOfOrNull { maxOf(evidenceOf(brain, it), watched[it] ?: 0) } ?: 0
            TasteTopic(label, shown, share = null, preferred = true, evidence = evidence, blocked = keys.any(isBlocked))
        }.sortedWith(compareByDescending<TasteTopic> { it.evidence }.thenBy { it.label })

private const val GROUP_LABEL_WORDS = InterestGroupNaming.MAX_NAMES

// A group is named by words of one subject; a commoner word still counts among its members.
private const val GROUP_NAME_MIN_SPECIFICITY = 0.5

/**
 * The learned interests in the groups the engine reads them in, strongest group first, each named
 * by its three strongest words: "Pixel · Android · Camera" says more than "Pixel" (#907). Picks and
 * words every subject uses stay out, as in [tasteTopics].
 */
internal fun tasteGroups(
    brain: UserBrain,
    clusters: List<NeuroClusters.TopicCluster>,
    pickKeys: Set<String>,
    specificity: (String) -> Double,
    count: Int,
    naming: TasteNaming? = null,
): List<TasteGroup> {
    val weights = brain.interests.topics

    fun held(cluster: NeuroClusters.TopicCluster) =
        cluster.topics.filter { key ->
            (weights[key] ?: 0.0) > 0.0 && key !in brain.blockedTopics && NeuroScoring.stripDomainTag(key) !in pickKeys
        }
    val groups =
        clusters
            .mapNotNull { cluster ->
                val members = held(cluster).filter { specificity(it) >= TASTE_MIN_SPECIFICITY }.sortedByDescending { weights.getValue(it) }
                if (members.isEmpty()) return@mapNotNull null
                // What is left of a group of picks once they are set apart is no interest the viewer watched.
                if (naming != null && members.none { (naming.watched[it] ?: 0) > 0 }) return@mapNotNull null
                cluster to members
            }.sortedByDescending { (cluster, _) -> cluster.mass }
            .let { listed -> naming?.inPhrases(listed) ?: listed }
            .take(count)
            .map { (cluster, members) ->
                Triple(cluster, naming?.ordered(members) { specificity(it) >= GROUP_NAME_MIN_SPECIFICITY }, members)
            }
    val strongest =
        groups
            .firstOrNull()
            ?.first
            ?.mass
            ?.takeIf { it > 0.0 } ?: 1.0
    // A word listed as its phrase goes when the phrase does, in whichever group the word sits; one two phrases share stays.
    val listed = groups.flatMap { (_, named, weighed) -> named?.members ?: weighed }
    val unlisted = groups.flatMapTo(HashSet()) { (cluster, _, _) -> held(cluster) } - listed.toSet()
    val holders = listed.flatMap { it.split(' ').distinct() }.groupingBy { it }.eachCount()
    return groups.map { (cluster, named, weighed) ->
        val shown = named?.members ?: weighed
        val hidden = shown.associateWith { key -> key.split(' ').distinct().filter { it in unlisted } }

        // A phrase listed in place of words is as strong as the weakest of them: a word several phrases hold says little of one.
        fun weightOf(key: String) = weights[key] ?: hidden.getValue(key).minOfOrNull { weights[it] ?: 0.0 }
        val top = shown.maxOfOrNull { weightOf(it) ?: 0.0 }?.takeIf { it > 0.0 } ?: 1.0
        val topics =
            shown.map { key ->
                TasteTopic(
                    key,
                    naming?.label(brain.displayForms, key) ?: NeuroDisplayForms.label(brain.displayForms, key),
                    weightOf(key)?.let { (it / top).toFloat() },
                    preferred = false,
                    evidence = maxOf(evidenceOf(brain, key), naming?.watched?.get(key) ?: 0),
                    standsFor = hidden.getValue(key).filter { holders[it] == 1 },
                )
            }
        TasteGroup(
            id = cluster.representative,
            label =
                (
                    named?.let { topics.take(it.names) }
                        ?: topics.filter { specificity(it.id) >= GROUP_NAME_MIN_SPECIFICITY }.ifEmpty { topics }
                ).take(GROUP_LABEL_WORDS)
                    .joinToString(" · ") { it.label },
            share = (cluster.mass / strongest).toFloat(),
            evidence = topics.maxOf { it.evidence },
            members = topics,
            pick = naming?.pickOf(cluster.topics) { weights[it] ?: 0.0 },
            keys = (shown + held(cluster) + topics.flatMap { it.standsFor }).distinct(),
        )
    }
}

/** The naming Your taste and Home's chips share ([InterestGroupNaming]). */
internal typealias TasteNaming = InterestGroupNaming
