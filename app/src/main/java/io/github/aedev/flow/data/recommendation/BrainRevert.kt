package io.github.aedev.flow.data.recommendation

/** What one piece of feedback did to the brain: the brain just before it and just after it. */
class BrainRevision internal constructor(
    internal val before: UserBrain,
    internal val after: UserBrain,
    /** The video whose title this feedback holds against cards like it ([NeuroTurnedDown]), when it does. */
    internal val turnedDown: String? = null,
)

/**
 * [current] with the change [revision] made taken back, keeping whatever else changed since. A field
 * the revision did not touch, or that has moved on again, keeps its current value; inside a map only
 * the keys the revision wrote are put back, so a feed shown in the meantime keeps its own history.
 */
internal fun undo(
    revision: BrainRevision,
    current: UserBrain,
): UserBrain {
    val before = revision.before
    val after = revision.after
    if (current == after) return before

    fun <T> field(read: UserBrain.() -> T): T {
        val now = current.read()
        return if (now == after.read()) before.read() else now
    }

    fun <K, V> map(read: UserBrain.() -> Map<K, V>): Map<K, V> = undoKeys(before.read(), after.read(), current.read())

    fun vector(read: UserBrain.() -> ContentVector): ContentVector = undoVector(before.read(), after.read(), current.read())

    val timeVectors =
        (before.timeVectors.keys + after.timeVectors.keys + current.timeVectors.keys)
            .mapNotNull { bucket ->
                val was = before.timeVectors[bucket]
                val set = after.timeVectors[bucket]
                val now = current.timeVectors[bucket]
                val kept =
                    when {
                        now == set -> was
                        now == null || was == null || set == null -> now
                        else -> undoVector(was, set, now)
                    }
                kept?.let { bucket to it }
            }.toMap()

    return UserBrain(
        timeVectors = timeVectors,
        timeBucketCounts = map { timeBucketCounts },
        globalVector = vector { globalVector },
        channelScores = map { channelScores },
        topicAffinities = map { topicAffinities },
        totalInteractions = field { totalInteractions },
        consecutiveSkips = field { consecutiveSkips },
        blockedTopics = field { blockedTopics },
        blockedChannels = field { blockedChannels },
        preferredTopics = field { preferredTopics },
        hasCompletedOnboarding = field { hasCompletedOnboarding },
        lastPersona = field { lastPersona },
        personaStability = field { personaStability },
        idfWordFrequency = map { idfWordFrequency },
        idfTotalDocuments = field { idfTotalDocuments },
        watchHistoryMap = map { watchHistoryMap },
        seenShortsHistory = map { seenShortsHistory },
        channelTopicProfiles = map { channelTopicProfiles },
        shortsVector = vector { shortsVector },
        recentVector = vector { recentVector },
        suppressedVideoIds = map { suppressedVideoIds },
        suppressedChannels = map { suppressedChannels },
        rejectionPatterns = map { rejectionPatterns },
        feedHistory = map { feedHistory },
        recentQueryTokens = field { recentQueryTokens },
        topicEvidence = map { topicEvidence },
        recentRelatedSeeds = map { recentRelatedSeeds },
        staleQueries = map { staleQueries },
        cooledSubjects = map { cooledSubjects },
        forgottenTopics = map { forgottenTopics },
        clusterRotation = map { clusterRotation },
        tagAffinities = map { tagAffinities },
        recentShortsSeeds = map { recentShortsSeeds },
        channelMemory = field { channelMemory },
        interestChips = field { interestChips },
        displayForms = map { displayForms },
        formatAffinity = map { formatAffinity },
        categoryAffinity = map { categoryAffinity },
        languageProfile = field { languageProfile },
        languageVotes = map { languageVotes },
        keyLanguage = field { keyLanguage },
        schemaVersion = field { schemaVersion },
    )
}

/** The [UserBrain] fields [undo] carries over; a new field must be added there and counted here. */
internal const val UNDONE_BRAIN_FIELDS = 42

private fun undoVector(
    was: ContentVector,
    set: ContentVector,
    now: ContentVector,
): ContentVector {
    if (now == set) return was

    fun <T> part(read: ContentVector.() -> T): T = if (now.read() == set.read()) was.read() else now.read()

    return ContentVector(
        topics = undoKeys(was.topics, set.topics, now.topics),
        duration = part { duration },
        pacing = part { pacing },
        complexity = part { complexity },
        isLive = part { isLive },
        formats = part { formats },
    )
}

private fun <K, V> undoKeys(
    before: Map<K, V>,
    after: Map<K, V>,
    current: Map<K, V>,
): Map<K, V> {
    if (current == after) return before
    if (before == after) return current
    val result = current.toMutableMap()
    for (key in before.keys + after.keys) {
        val was = before[key]
        val set = after[key]
        if (was == set || current[key] != set) continue
        if (was == null) result.remove(key) else result[key] = was
    }
    return result
}
