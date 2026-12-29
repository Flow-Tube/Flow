/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * Flow is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 of the License.
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import io.github.aedev.flow.data.contentfilter.aislist.AiListMatcher
import io.github.aedev.flow.data.contentfilter.isMembersOnly
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.utils.traced
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract
import kotlin.math.ln
import kotlin.math.log10

/**
 * Flow Neuro Engine (V10.0 — Channel Intelligence + Shorts Vector + Anti-Rec + Momentum)
 *
 * Client-side hybrid recommendation: Vector Space Model + Heuristic Rules.
 *
 * This file is the thin orchestrator that delegates all heavy logic to:
 * - NeuroModels.kt    — data classes and enums
 * - NeuroScoring.kt   — scoring factor calculators and constants
 * - NeuroVectorMath.kt — vector algebra (cosine similarity, vector adjustment)
 * - NeuroTokenizer.kt  — tokenization, IDF, feature extraction
 * - NeuroStorage.kt    — DataStore persistence, export/import, migration
 * - NeuroDiscovery.kt  — smart query generation (V2)
 */
class FlowNeuroEngine internal constructor(
    private val appContext: Context,
    private val storage: NeuroStorage,
    private val contentStore: NeuroContentStore,
    private val categoryStore: NeuroCategoryStore = NeuroCategoryStore(appContext),
    private val coWatchStore: NeuroCoWatchStore = NeuroCoWatchStore(appContext),
    learningPaused: (suspend () -> Boolean)? = null,
    private val rankRandom: java.util.Random? = null,
    titleSearching: (suspend () -> Boolean)? = null,
    liveInterests: (suspend () -> Boolean)? = null,
    narrowTaste: (suspend () -> Boolean)? = null,
) {
    constructor(appContext: Context) : this(appContext, NeuroStorage(appContext), NeuroContentStore(appContext))

    companion object {
        private const val TAG = "FlowNeuroEngine"

        /** The watched video's own title is one seen title; a second one bears a phrase out. */
        private const val SEEN_TWICE = 2

        /** What a pick weighs when it is planted, however it was chosen: at first run, later, from a backup, or learned again. */
        internal const val PICK_WEIGHT = 0.40

        /** A pick nothing the viewer watched, liked or searched held still lifts what matches it, behind the picks that were watched. */
        internal const val UNWATCHED_PICK_WEIGHT = 0.20

        // ── Orchestrator-only constants ──
        // Trace sections the startup and Home benchmarks read (#1301).
        const val TRACE_INIT = "neuro.init"
        const val TRACE_RANK = "neuro.rank"

        // A refresh ranks about 600 candidates; a smaller cache missed on every one of them.
        private const val FEATURE_CACHE_MAX = 700
        private const val SESSION_TOPIC_HISTORY_MAX = 50
        private const val SAVE_DEBOUNCE_MS = 5000L

        /** Impressions, rotation and cooldown state change on every scroll and feed load; none needs a fast save. */
        private const val BOOKKEEPING_SAVE_DEBOUNCE_MS = 30_000L

        // ── Suppression constants ──

        /** How long a channel stays hard-suppressed before escalating to a full block */
        private const val CHANNEL_SUPPRESSION_DAYS = 14L

        /** "Not interested" on a video never expires; past this many marks the oldest are dropped. */
        internal const val MAX_SUPPRESSED_VIDEOS = 5_000

        /** Max suppressed channel entries to prevent unbounded growth */
        private const val MAX_SUPPRESSED_CHANNELS = 100

        private const val TOPIC_EVIDENCE_MAX_ENTRIES = 500

        private const val COUNTED_DOCUMENTS_MAX = 500

        /** Opened videos whose related lists wait for a real watch or a like ([NeuroCoWatchStore]). */
        private const val PENDING_RELATED_MAX = 30

        /** The most a channel watched alongside the viewer's own adds to a score. */
        internal const val COWATCH_MAX_PRIOR = 0.04

        /** Where a channel's score starts; a watch moves it above, a rejection below. */
        private const val NEUTRAL_CHANNEL_SCORE = 0.5

        /** A subscription teaches its channel name about half what a full watch teaches. */
        private const val SUBSCRIPTION_RATE = 0.08

        // ── Import bootstrap constants ──
        private const val SUBSCRIPTION_SEED_WEIGHT = 0.25

        /**
         * A subscription list carries no dates, so a channel followed years ago seeds as strongly as
         * one followed last week. Seeds stay below the established tier so watching decides which
         * of them last (#1030).
         */
        internal const val SUBSCRIPTION_SEED_CAP = NeuroVectorMath.ESTABLISHED_TOPIC_THRESHOLD - 0.01

        /**
         * An imported history ends cold start and warm-up but no more: counting every imported
         * video as an interaction damps all later learning as if the person had used Flow for
         * months (#1030).
         */
        internal const val HISTORY_BOOTSTRAP_MAX_INTERACTIONS = NeuroScoring.ONBOARDING_WARMUP_INTERACTIONS

        @Volatile
        private var instance: FlowNeuroEngine? = null

        fun getInstance(context: Context): FlowNeuroEngine =
            instance ?: synchronized(this) {
                instance ?: FlowNeuroEngine(context.applicationContext).also {
                    instance = it
                }
            }

        private fun requireInstance(): FlowNeuroEngine =
            instance ?: error("FlowNeuroEngine not initialized. Call initialize(context) first.")

        // ── Backward-compatible forwarding API ──

        suspend fun initialize(context: Context) = getInstance(context).initialize()

        suspend fun rank(
            candidates: List<Video>,
            userSubs: Set<String>,
            minRelevance: Double = 0.0,
            trace: RankTrace? = null,
        ): List<Video> = requireInstance().rank(candidates, userSubs, minRelevance, trace)

        suspend fun shownDespiteBlockedTopics(
            videos: List<Video>,
            userSubs: Set<String>,
        ): Set<String> = requireInstance().shownDespiteBlockedTopics(videos, userSubs)

        internal suspend fun splitLive(videos: List<Video>): LiveSplit<Video> = requireInstance().splitLive(videos)

        internal fun allowLive(strength: LiveStrength) = requireInstance().allowLive(strength)

        internal suspend fun syncLengthBand(recent: suspend () -> List<NeuroLengthBand.Play>) = requireInstance().syncLengthBand(recent)

        /** True for a video of a length the viewer all but never watches ([NeuroLengthBand.isRare]). */
        internal fun isRareLength(video: Video): Boolean = instance?.lengthBand()?.isRare(video) == true

        internal suspend fun liveTiers(videos: List<Video>): Map<String, LiveTier> = requireInstance().liveTiers(videos)

        internal suspend fun backfillLivePlays(recent: suspend () -> List<LiveTitlePlay>) = requireInstance().backfillLivePlays(recent)

        /** True while the interests are being learned again from the watch history, or put back ([NeuroTitleRebuild]). */
        val rebuildingInterests: StateFlow<Boolean> get() = NeuroTitleInterests.rebuilding

        internal suspend fun syncTitleInterests(
            context: Context,
            stillInHistory: suspend (Set<String>) -> Int,
            history: suspend () -> List<WatchedRow>,
        ) = getInstance(context).syncTitleInterests(stillInHistory, history)

        suspend fun recordFeedImpressions(ids: List<String>) = requireInstance().recordFeedImpressions(ids)

        suspend fun generateDiscoveryQueries(resetDepth: Boolean = false): List<String> =
            requireInstance().generateDiscoveryQueries(resetDepth)

        suspend fun selectRelatedSeeds(
            candidates: List<GraphSeedInput>,
            maxSeeds: Int = 4,
            longTermCandidates: List<GraphSeedInput> = emptyList(),
        ): List<String> = requireInstance().selectRelatedSeeds(candidates, maxSeeds, longTermCandidates)

        fun seedsSpentAtAnyAge(): Set<String> = requireInstance().seedsSpentAtAnyAge()

        suspend fun needsOnboarding(): Boolean = requireInstance().needsOnboarding()

        suspend fun topTopicsFor(
            video: Video,
            limit: Int,
        ): List<String> = requireInstance().topTopicsFor(video, limit)

        suspend fun getBrainSnapshot(): UserBrain = requireInstance().getBrainSnapshot()

        internal suspend fun diagnosticState(): NeuroDiagnosticState = requireInstance().diagnosticState()

        internal suspend fun neighbourChannels(subscribed: Set<String>): List<NeighbourChannels.Neighbour> =
            requireInstance().neighbourChannels(subscribed)

        internal suspend fun coWatchChannelNames(): Map<String, String> = requireInstance().coWatchChannelNames()

        internal suspend fun interestClusters(brain: UserBrain): List<NeuroClusters.TopicCluster> =
            requireInstance().interestClusters(brain)

        /** How many watched videos held each interest in their title, none while the interests were not rebuilt. */
        internal fun watchedVideos(): Map<String, Int> = instance?.watchedVideos().orEmpty()

        /** Single words the viewer only ever watched inside phrases, with their phrase; none while the interests were not rebuilt. */
        internal fun boundWords(): Map<String, String> = instance?.boundWords().orEmpty()

        /** What names the viewer's groups on Your taste and on Home's chips; none while title reading taught no subject. */
        internal suspend fun groupNaming(brain: UserBrain): InterestGroupNaming? = instance?.groupNaming(brain)

        /** How specific [key] is in general language ([NeuroSpecificity]); 1 before the engine starts. */
        fun specificity(key: String): Double = instance?.specificity(key) ?: 1.0

        suspend fun getSavedBrainSnapshot(): UserBrain = requireInstance().getSavedBrainSnapshot()

        suspend fun updateChannelMemory(
            bookkeeping: Boolean,
            transform: (ChannelMemoryState) -> ChannelMemoryState,
        ) = requireInstance().updateChannelMemory(bookkeeping, transform)

        suspend fun interestChips(now: Long = System.currentTimeMillis()): List<InterestChip> = requireInstance().interestChips(now)

        fun outsideCategory(
            videos: List<Video>,
            category: String,
        ): Set<String> = requireInstance().outsideCategory(videos, category)

        suspend fun noteRelated(
            context: Context,
            videoId: String,
            related: List<Video>,
        ) = getInstance(context).noteRelated(videoId, related)

        suspend fun explorationQueries(limit: Int): List<String> = requireInstance().explorationQueries(limit)

        suspend fun setQueryStale(
            query: String,
            stale: Boolean,
        ) = requireInstance().setQueryStale(query, stale)

        suspend fun rejectedByPattern(videos: List<Video>): Set<String> = requireInstance().rejectedByPattern(videos)

        suspend fun tasteAffinity(videos: List<Video>): Map<String, Double> = requireInstance().tasteAffinity(videos)

        suspend fun noteSessionTopics(topics: List<String>) = requireInstance().noteSessionTopics(topics)

        suspend fun clusterKeys(videos: List<Video>): Map<String, String> = requireInstance().clusterKeys(videos)

        suspend fun primaryTopics(videos: List<Video>): Map<String, String> = requireInstance().primaryTopics(videos)

        suspend fun shareByInterest(ranked: List<Video>): List<Video> = requireInstance().shareByInterest(ranked)

        fun getPersona(brain: UserBrain): FlowPersona = requireInstance().getPersona(brain)

        suspend fun markNotInterested(video: Video) = requireInstance().markNotInterested(video)

        suspend fun markRepetitive(
            context: Context,
            video: Video,
        ) = getInstance(context).markRepetitive(video)

        suspend fun cooledSubjects(): CooledSubjects = requireInstance().cooledSubjects()

        suspend fun markNotInterested(
            context: Context,
            video: Video,
        ) = getInstance(context).markNotInterested(video)

        suspend fun revert(
            context: Context,
            revision: BrainRevision,
        ) = getInstance(context).revert(revision)

        suspend fun onVideoInteraction(
            video: Video,
            interactionType: InteractionType,
            percentWatched: Float = 0f,
        ) = requireInstance().onVideoInteraction(video, interactionType, percentWatched)

        suspend fun onVideoInteraction(
            context: Context,
            video: Video,
            interactionType: InteractionType,
            percentWatched: Float = 0f,
        ) = getInstance(context).onVideoInteraction(video, interactionType, percentWatched)

        suspend fun hasLearnedWatch(
            context: Context,
            videoId: String,
        ) = getInstance(context).hasLearnedWatch(videoId)

        suspend fun noteMarkedWatched(
            context: Context,
            videoId: String,
            played: Float,
            stillPlaying: Boolean,
        ) = getInstance(context).noteMarkedWatched(videoId, played, stillPlaying)

        suspend fun forgetMarkedWatched(
            context: Context,
            videoId: String,
        ) = getInstance(context).forgetMarkedWatched(videoId)

        /**
         * Fire-and-forget variant on the engine's own scope. Safe to call from
         * lifecycle teardown (e.g. ViewModel.onCleared) where viewModelScope is dead.
         */
        fun onVideoInteractionAsync(
            context: Context,
            video: Video,
            interactionType: InteractionType,
            percentWatched: Float = 0f,
            viewerChose: Boolean = true,
        ) = getInstance(context).onVideoInteractionAsync(video, interactionType, percentWatched, viewerChose)

        suspend fun onChannelSubscriptionChanged(
            context: Context,
            channelId: String,
            channelName: String,
            subscribed: Boolean,
        ) = getInstance(context).onChannelSubscriptionChanged(channelId, channelName, subscribed)

        suspend fun onSearchQuery(
            context: Context,
            query: String,
        ) = getInstance(context).onSearchQuery(query)

        suspend fun reportQueryResultNovelty(
            query: String,
            novelRatio: Double,
        ) = requireInstance().reportQueryResultNovelty(query, novelRatio)

        suspend fun getRecentlyShownVideoIds(withinHours: Long = 48L): Set<String> = requireInstance().getRecentlyShownVideoIds(withinHours)

        suspend fun getExcludedChannelIds(): Set<String> = requireInstance().getExcludedChannelIds()

        suspend fun feedExclusions(): FeedExclusions = requireInstance().feedExclusions()

        suspend fun blockedContentMatcher(): (title: String, channelName: String) -> Boolean = requireInstance().blockedContentMatcher()

        suspend fun selectShortsSeeds(
            candidates: List<ShortsSeedInput>,
            maxSeeds: Int = 2,
        ): List<String> = requireInstance().selectShortsSeeds(candidates, maxSeeds)

        suspend fun onChannelTagsLearned(
            context: Context,
            channelId: String,
            tags: List<String>,
            description: String?,
        ) = getInstance(context).onChannelTagsLearned(channelId, tags, description)

        suspend fun onChannelUploadsObserved(uploads: List<Video>) = requireInstance().onChannelUploadsObserved(uploads)

        suspend fun completeOnboarding(selectedTopics: Set<String>) = requireInstance().completeOnboarding(selectedTopics)

        suspend fun completeOnboarding(
            context: Context,
            selectedTopics: Set<String>,
        ) = getInstance(context).completeOnboarding(selectedTopics)

        suspend fun exportBrainToStream(output: OutputStream): Boolean = requireInstance().exportBrainToStream(output)

        suspend fun importBrainFromStream(input: InputStream): Boolean = requireInstance().importBrainFromStream(input)

        suspend fun importBrainFromStream(
            context: Context,
            input: InputStream,
        ): Boolean = getInstance(context).importBrainFromStream(input)

        suspend fun bootstrapFromSubscriptions(channelNames: List<String>) = requireInstance().bootstrapFromSubscriptions(channelNames)

        suspend fun bootstrapFromSubscriptions(
            context: Context,
            channelNames: List<String>,
        ) = getInstance(context).bootstrapFromSubscriptions(channelNames)

        suspend fun bootstrapFromWatchHistory(videos: List<Video>) = requireInstance().bootstrapFromWatchHistory(videos)

        suspend fun bootstrapFromWatchHistory(
            context: Context,
            videos: List<Video>,
        ) = getInstance(context).bootstrapFromWatchHistory(videos)

        suspend fun resetBrain() = requireInstance().resetBrain()

        suspend fun resetBrain(context: Context) = getInstance(context).resetBrain()

        suspend fun recordSeenShorts(shortIds: List<String>) = requireInstance().recordSeenShorts(shortIds)

        suspend fun getRecentlySeenShorts(): Set<String> = requireInstance().getRecentlySeenShorts()

        suspend fun getPreferredTopics(): Set<String> = requireInstance().getPreferredTopics()

        suspend fun getBlockedTopics(): Set<String> = requireInstance().getBlockedTopics()

        suspend fun isTopicBlocked(topic: String): Boolean = requireInstance().isTopicBlocked(topic)

        suspend fun addPreferredTopic(topic: String) = requireInstance().addPreferredTopic(topic)

        suspend fun addPreferredTopic(
            context: Context,
            topic: String,
        ) = getInstance(context).addPreferredTopic(topic)

        suspend fun removePreferredTopic(topic: String) = requireInstance().removePreferredTopic(topic)

        fun pickKeys(brain: UserBrain): Set<String> = requireInstance().pickKeys(brain)

        fun pickKeysByLabel(brain: UserBrain): Map<String, List<String>> = requireInstance().pickKeysByLabel(brain)

        /** Whether [key] is one the viewer blocked, as learning reads their blocks ([NeuroBlockedKeys]). */
        internal fun isBlockedKey(
            brain: UserBrain,
            key: String,
        ): Boolean = instance?.blockedKeys(brain)?.holds(key) == true

        suspend fun removePreferredTopic(
            context: Context,
            topic: String,
        ) = getInstance(context).removePreferredTopic(topic)

        suspend fun addBlockedTopic(topic: String) = requireInstance().addBlockedTopic(topic)

        suspend fun forgetTopics(
            context: Context,
            keys: Collection<String>,
        ) = getInstance(context).forgetTopics(keys)

        suspend fun addBlockedTopic(
            context: Context,
            topic: String,
        ) = getInstance(context).addBlockedTopic(topic)

        suspend fun removeBlockedTopic(topic: String) = requireInstance().removeBlockedTopic(topic)

        suspend fun removeBlockedTopic(
            context: Context,
            topic: String,
        ) = getInstance(context).removeBlockedTopic(topic)

        suspend fun restoreContentPreferences(
            context: Context,
            preferredTopics: Set<String>,
            blockedTopics: Set<String>,
            blockedChannels: Set<String>,
        ) = getInstance(context).restoreContentPreferences(
            preferredTopics,
            blockedTopics,
            blockedChannels,
        )

        suspend fun unblockChannel(channelId: String) = requireInstance().unblockChannel(channelId)

        suspend fun unblockChannel(
            context: Context,
            channelId: String,
        ) = getInstance(context).unblockChannel(channelId)

        suspend fun blockChannel(channelId: String) = requireInstance().blockChannel(channelId)

        suspend fun blockChannel(
            context: Context,
            channelId: String,
        ) = getInstance(context).blockChannel(channelId)

        val TOPIC_CATEGORIES: List<TopicCategory>
            get() = NeuroTopicCatalog.TOPIC_CATEGORIES
    }

    // ── Module Instances ──
    private val tokenizer = NeuroTokenizer()
    private val playerPreferences by lazy { PlayerPreferences(appContext) }
    private val isLearningPaused: suspend () -> Boolean = learningPaused ?: { playerPreferences.isDeepFlowCurrentlyActive() }

    /** Searching by watched titles, on unless switched off in Diagnostics (#907). */
    private val titleSearchingGiven = titleSearching
    private val isTitleSearching: suspend () -> Boolean = titleSearching ?: ::readTitleSearching

    /** A switch that cannot be read counts as off, so a failed read never stops a watch from being learned. */
    private suspend fun readTitleSearching(): Boolean =
        try {
            playerPreferences.homeTitlePhrases.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }

    /**
     * Staying close to the viewer's interests, off unless they switch it on in Your taste: Home's
     * lanes then keep a channel they do not know only for a video about a stronger interest, and
     * Home neither searches nor makes room for something new. Everyone else's feed is untouched.
     */
    private val isNarrow: suspend () -> Boolean = narrowTaste ?: ::readNarrowTaste

    private suspend fun readNarrowTaste(): Boolean =
        try {
            playerPreferences.homeNarrowTaste.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }

    private val titleSearches by lazy { NeuroTitleSearches(tokenizer, contentStore) }

    /** Following live interests rides on the title-reading switch: it needs the same reading of a title. */
    private val isFollowingLive: suspend () -> Boolean = liveInterests ?: isTitleSearching

    private val liveTitles by lazy { NeuroLiveTitles(tokenizer, contentStore) }

    /** The subjects title reading found in the watch history; titles are keyed by them from here on ([NeuroSubjects]). */
    @Volatile
    private var subjects = SubjectLexicon.EMPTY
    private var subjectsAt = -1
    private val subjectReader by lazy { NeuroSubjects(tokenizer) }
    private val titleInterests by lazy { NeuroTitleInterests(storage, contentStore) }

    internal fun useSubjects(lexicon: SubjectLexicon) {
        subjects = lexicon
        tokenizer.subjectPhrases = lexicon.phrases
        // The empty lexicon is title reading turned off; a history without subjects still has its own.
        tokenizer.titleKeys = titleKeys.takeIf { lexicon !== SubjectLexicon.EMPTY }
        tokenizer.standsAlone = ::standsAlone
        tokenizer.namedElsewhere = lexicon.held::contains
        synchronized(featureCache) { featureCache.clear() }
    }

    /** Keeps [subjects] in step with the watched videos the content store holds; nothing while the interests were not rebuilt. */
    private fun followSubjects() {
        if (contentStore.revision == subjectsAt) return
        subjectsAt = contentStore.revision
        val rebuilt = contentStore.watchedReadAt != 0L
        if (!rebuilt && subjects.isEmpty) return
        val lexicon = if (rebuilt) NeuroSubjects.lexicon(contentStore.watched(), System.currentTimeMillis()) else SubjectLexicon.EMPTY
        val same = lexicon.phrases == subjects.phrases && lexicon.words == subjects.words && lexicon.alone == subjects.alone
        if (same && (tokenizer.titleKeys != null) == rebuilt) subjects = lexicon else useSubjects(lexicon)
    }

    private val contextLock = Any()
    private var contextsAt = -1
    private var contexts = NeuroTopicContexts.Contexts.NONE
    private var contextGroupsFor: Set<String> = emptySet()
    private var contextGroups: List<List<String>> = emptyList()
    private var channelInterests = NeuroChannelInterests.Channels.NONE
    private var watchedTagKeys: Set<String> = emptySet()

    /** What each interest was watched in, read again only when the content store changed; none while the interests were not rebuilt. */
    private fun topicContexts(): NeuroTopicContexts.Contexts =
        synchronized(contextLock) {
            if (contentStore.revision != contextsAt) {
                contextsAt = contentStore.revision
                val rebuilt = contentStore.watchedReadAt != 0L
                contexts =
                    if (rebuilt) {
                        NeuroTopicContexts.of(
                            contentStore.watchedById(),
                            contentStore.playsById(),
                        )
                    } else {
                        NeuroTopicContexts.Contexts.NONE
                    }
                channelInterests =
                    if (rebuilt) {
                        NeuroChannelInterests.of(
                            contentStore.watchedById().values,
                            ::tagKeys,
                        )
                    } else {
                        NeuroChannelInterests.Channels.NONE
                    }
                watchedTagKeys = if (rebuilt) contentStore.watched().flatMapTo(HashSet()) { it.tags.flatMap(::tagKeys) } else emptySet()
                contextGroupsFor = emptySet()
                contextGroups = emptyList()
            }
            contexts
        }

    /**
     * [brain]'s learned interests in the groups their watched titles put them in ([NeuroTopicContexts]).
     * The picks stay out: the catalog groups them, and the feed shares its places by that group.
     */
    private fun contextGroupsOf(brain: UserBrain): List<List<String>> =
        synchronized(contextLock) {
            val known = topicContexts()
            if (known.vectors.isEmpty()) return emptyList()
            val picks = pickKeys(brain)
            val topics =
                brain.interests.topics.keys.mapNotNullTo(
                    HashSet(),
                ) { key -> NeuroScoring.stripDomainTag(key).takeIf { it !in picks } }
            if (topics != contextGroupsFor) {
                contextGroupsFor = topics
                contextGroups = NeuroTopicContexts.besidePhrases(known, NeuroTopicContexts.groups(known, topics))
            }
            contextGroups
        }

    /** The channels whose names the viewer's titles taught as keys, with what each makes; none while the interests were not rebuilt. */
    internal fun channelInterests(): NeuroChannelInterests.Channels =
        synchronized(contextLock) {
            topicContexts()
            channelInterests
        }

    /** The key a channel's name is in titles that carry it, as [NeuroContentStore.StoredWatch.by] keeps it. */
    private fun channelKey(name: String): String = tokenizer.tokenize(name).joinToString(" ")

    private fun tagKeys(tag: String): List<String> {
        val words = tokenizer.tokenize(tag)
        return if (words.size in 2..NeuroKeySpec.MAX_RUN_WORDS) words + words.joinToString(" ") else words
    }

    /**
     * How each interest that says too little alone is searched ([NeuroSearchContexts]). A word the
     * frequency table holds is an everyday one. A word that is no subject is searched when titles
     * used it as a name of its own: alone in three watched titles, or alone in one and held by
     * [NeuroSearchContexts.WATCHED_OFTEN]; set on one viewer's history. Its parent is the pick its
     * own titles were closest to.
     */
    internal fun searchContexts(brain: UserBrain): NeuroSearchContexts.Searches {
        val known = topicContexts()
        if (known.vectors.isEmpty()) return NeuroSearchContexts.Searches.NONE
        val channels = channelInterests().without(pickKeys(brain)).names.keys
        return NeuroSearchContexts.of(
            groups = contextGroupsOf(brain).map { group -> group.filter { it !in channels } },
            weights = brain.interests.topics,
            picks = pickKeys(brain),
            subjects = subjectKeys(),
            videos = known.videos,
            common = { word -> tokenizer.specificity(word) < 1.0 },
            named = { word ->
                val alone = known.alone[word] ?: 0
                alone >= NeuroSubjects.MIN_VIDEOS_ALONE || (alone > 0 && (known.videos[word] ?: 0) >= NeuroSearchContexts.WATCHED_OFTEN)
            },
        ) { key -> pickOver(listOf(key), brain, NeuroTopicContexts.UNDER) }
    }

    /**
     * [brain] as the searches read it: no channel's name is an interest, and what the channel makes
     * holds the weight its name had.
     */
    internal fun withChannelsAsMade(
        brain: UserBrain,
        channels: NeuroChannelInterests.Channels,
    ): UserBrain {
        if (channels.names.isEmpty()) return brain

        fun made(vector: ContentVector): ContentVector {
            val topics = HashMap(vector.topics)
            channels.names.keys.forEach { name ->
                val weight = topics.remove(name) ?: return@forEach
                channels.inPlaceOf(name).forEach { key -> topics[key] = maxOf(topics[key] ?: 0.0, weight) }
            }
            return vector.copy(topics = topics)
        }
        return brain.copy(
            globalVector = made(brain.globalVector),
            recentVector = made(brain.recentVector),
            timeVectors = brain.timeVectors.mapValues { (_, vector) -> made(vector) },
        )
    }

    internal fun subjectKeys(): Set<String> = subjects.let { it.phrases + it.words }

    internal fun watchedVideos(): Map<String, Int> = topicContexts().videos

    /**
     * The pick [topics] were watched closest to, when title reading can tell ([NeuroTopicContexts.nearest]).
     * A pick that is a word of theirs is no heading for them: "Code" was watched in the titles of "Claude Code".
     */
    internal fun pickOver(
        topics: Collection<String>,
        brain: UserBrain,
        near: Double = NeuroTopicContexts.NEAR,
    ): String? {
        val own = topics.flatMapTo(HashSet()) { it.split(' ') }
        return NeuroTopicContexts.nearest(topicContexts(), topics, pickKeys(brain).filter { it !in own }, near)
    }

    private val titleKeys by lazy { NeuroTitleKeys(tokenizer) }

    /** The keys [title] teaches, as [NeuroContentStore.StoredWatch.words] keeps them. */
    private fun titleWords(title: String): List<String> = titleKeys.stored(title)

    @Volatile
    private var livePicks: Pair<Set<String>, Set<String>> = emptySet<String>() to emptySet()

    /** An everyday word alone in a title stays a topic when the viewer picked it or keeps watching it so ([TitleKeys.plain]). */
    private fun standsAlone(word: String): Boolean {
        val known = subjects
        if (word in known.words || word in known.alone) return true
        val picks = currentUserBrain.preferredTopics
        val memo = livePicks
        val keys = if (memo.first === picks) memo.second else picks.flatMapTo(HashSet(), tokenizer::keysOf).also { livePicks = picks to it }
        return word in keys
    }

    /**
     * [vector] of [video] with each single word weighed by how close the title is to the titles the
     * viewer watched that word in ([NeuroTopicContexts.inContext]). Picks and phrases count as they are.
     */
    internal fun inContext(
        video: Video,
        vector: ContentVector,
        picks: Set<String>,
    ): ContentVector {
        val known = topicContexts()
        if (known.vectors.isEmpty()) return vector
        var title: FloatArray? = null
        var weighed: HashMap<String, Double>? = null
        for ((key, weight) in vector.topics) {
            val word = NeuroScoring.stripDomainTag(key)
            if (' ' in word || word in picks) continue
            val context = known.vectors[word] ?: continue
            val read = title ?: liveTitles.vectorOf(video.title)?.also { title = it } ?: return vector
            val share = NeuroTopicContexts.inContext(NeuroTitleVectors.cosine(read, context))
            if (share < 1.0) (weighed ?: HashMap(vector.topics).also { weighed = it })[key] = weight * share
        }
        return weighed?.let { vector.copy(topics = it) } ?: vector
    }

    /**
     * Phrases one watched title wrote that nothing else bears out: no second watched video, no
     * other seen title, no creator's tag. One title's wording is no interest yet ("models
     * incoming"), so they are learned, and neither listed nor searched until a second witness comes.
     */
    internal fun unwitnessedPhrases(idf: IdfSnapshot): Set<String> {
        val known = topicContexts()
        if (known.videos.isEmpty()) return emptySet()
        val tagged = synchronized(contextLock) { watchedTagKeys }
        return known.videos.keys.filterTo(HashSet()) { key ->
            ' ' in key &&
                known.videos[key] == 1 &&
                key !in subjects.phrases &&
                key !in tagged &&
                (idf.wordFrequency[key] ?: 0) < SEEN_TWICE &&
                !tokenizer.isKnownPhrase(key, idf)
        }
    }

    internal suspend fun unwitnessedPhrases(): Set<String> = unwitnessedPhrases(takeIdfSnapshotSafe())

    /** The interests of [brain] among the [unwitnessedPhrases]. */
    internal fun oneVideoPhrases(
        brain: UserBrain,
        idf: IdfSnapshot,
    ): Set<String> =
        unwitnessedPhrases(idf).let { alone ->
            brain.globalVector.topics.keys
                .filterTo(HashSet()) { it in alone }
        }

    /**
     * Phrases only one channel bears out ([NeuroTopicContexts.oneChannel]): no creator's tag, no
     * title seen beyond the watched ones. They stay interests and are not searched until a second
     * channel or a fourth video comes: "copper kettle" is one creator's series, not a subject.
     */
    internal fun oneChannelPhrases(idf: IdfSnapshot): Set<String> {
        if (contentStore.watchedReadAt == 0L) return emptySet()
        val tagged = synchronized(contextLock) { watchedTagKeys }
        return NeuroTopicContexts
            .oneChannel(contentStore.watched())
            .filterTo(HashMap()) { (key, videos) -> key !in tagged && (idf.wordFrequency[key] ?: 0) <= videos }
            .keys
    }

    /**
     * [brain] as search generation reads it once [keys] are not to be searched. They leave what
     * channels teach and what was watched together too: a topic the vector no longer knows and a
     * liked channel still teaches is exactly what exploration guesses at.
     */
    private fun withoutTopics(
        brain: UserBrain,
        keys: Set<String>,
    ): UserBrain =
        brain.copy(
            globalVector = brain.globalVector.copy(topics = brain.globalVector.topics - keys),
            recentVector = brain.recentVector.copy(topics = brain.recentVector.topics - keys),
            timeVectors = brain.timeVectors.mapValues { (_, vector) -> vector.copy(topics = vector.topics - keys) },
            channelTopicProfiles =
                brain.channelTopicProfiles.mapValues { (_, profile) ->
                    if (profile.keys.none(keys::contains)) {
                        profile
                    } else {
                        profile -
                            keys
                    }
                },
            topicAffinities = brain.topicAffinities.filterKeys { pair -> pair.split('|').none(keys::contains) },
        )

    /** Single words the viewer only ever watched inside phrases, each with the phrase to list in its place ([NeuroTopicContexts.bound]). */
    internal fun boundWords(): Map<String, String> = NeuroTopicContexts.bound(topicContexts(), subjects.words)

    /** When a watch being learned happened: now, or the time of the history row [NeuroTitleRebuild] replays. */
    @Volatile
    internal var learningAt: Long? = null

    private fun learningNow(): Long = learningAt ?: System.currentTimeMillis()

    /**
     * Brings the interests in line with the title-reading switch: on, they are learned again from
     * [history]; off, the ones from before come back. Does nothing when they already match it, or
     * when too few of the videos they were learned from are [stillInHistory].
     */
    internal suspend fun syncTitleInterests(
        stillInHistory: suspend (Set<String>) -> Int = { it.size },
        history: suspend () -> List<WatchedRow>,
    ) {
        if (isLearningPaused()) return
        val wanted = titleSwitch() ?: return
        withBrainLock { followSubjects() }
        var read: List<WatchedRow>? = null
        titleInterests.sync(
            wanted = wanted,
            history = { history().also { read = it } },
            subjects = subjectReader,
            words = ::titleWords,
            channel = ::channelKey,
            stillInHistory = stillInHistory,
            live = { getBrainSnapshot() },
            learnAside = ::learnAside,
            adopt = { lexicon, next ->
                withBrainLock {
                    val current = deepFlowBookkeeping.persistable(currentUserBrain)
                    next(current)?.let { adopted ->
                        subjectsAt = contentStore.revision
                        useSubjects(lexicon)
                        // The interests from before title reading come back as they were kept: without what was removed since.
                        val brain = unwatchedPicksBehind(NeuroForgotten.scrub(adopted))
                        currentUserBrain = brain
                        idfWordFrequency = brain.idfWordFrequency.toMutableMap()
                        idfTotalDocuments = brain.idfTotalDocuments
                        countedDocuments.clear()
                        storage.save(deepFlowBookkeeping.persistable(brain))
                    }
                }
                contentStore.persistIfDirty()
            },
        )
        if (wanted) lowerUnwatchedPicks()
        val rows = read
        if (wanted && rows != null && isFollowingLive()) {
            // Live interests look back a few weeks; telling a turned-down title from a watched one takes all of these.
            withContext(
                Dispatchers.Default,
            ) {
                liveTitles.backfill(
                    NeuroWatchGrades.applied(rows, contentStore.grades).map {
                        LiveTitlePlay(it.video.id, it.video.title, it.video.timestamp)
                    },
                )
            }
            contentStore.persistIfDirty()
        }
    }

    private val unwatchedPicksLowered =
        java.util.concurrent.atomic
            .AtomicBoolean(false)

    /**
     * Once per process, lowers the never-watched picks the brain still holds above [UNWATCHED_PICK_WEIGHT]:
     * they were planted before a pick's weight asked whether it was watched. Watched, they grow again.
     */
    private suspend fun lowerUnwatchedPicks() {
        if (!unwatchedPicksLowered.compareAndSet(false, true)) return
        withContext(Dispatchers.Default) {
            withBrainLock {
                val lowered = unwatchedPicksBehind(currentUserBrain)
                if (lowered !== currentUserBrain) {
                    currentUserBrain = lowered
                    storage.save(deepFlowBookkeeping.persistable(lowered))
                }
            }
        }
    }

    /** The switch as it is saved, or null when it cannot be read: a failed read must not put the old interests back. */
    private suspend fun titleSwitch(): Boolean? =
        titleSearchingGiven?.invoke() ?: try {
            playerPreferences.homeTitlePhrases.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** What an engine that starts from [start] learns from [rows], keyed by [lexicon]; nothing of it is saved. */
    private suspend fun learnAside(
        start: UserBrain,
        picks: Set<String>,
        rows: List<WatchedRow>,
        lexicon: SubjectLexicon,
    ): UserBrain {
        val aside =
            FlowNeuroEngine(
                appContext,
                NeuroStorage(appContext, held = start.copy(forgottenTopics = currentUserBrain.forgottenTopics)),
                NeuroContentStore(appContext, persisted = false),
                categoryStore,
                coWatchStore,
                learningPaused = { false },
                titleSearching = { false },
                liveInterests = { false },
            )
        try {
            aside.startAside(start.copy(forgottenTopics = currentUserBrain.forgottenTopics))
            aside.useSubjects(lexicon)
            if (picks.isNotEmpty()) aside.completeOnboarding(picks)
            NeuroTitleRebuild.replay(aside, rows)
            aside.awaitWrites()
            return aside.getBrainSnapshot()
        } finally {
            aside.shutdown()
        }
    }

    /** Starts from [brain] without reading or writing a file. */
    private suspend fun startAside(brain: UserBrain) {
        brainMutex.withLock {
            currentUserBrain = withLanguageProfile(brain)
            idfWordFrequency = currentUserBrain.idfWordFrequency.toMutableMap()
            idfTotalDocuments = currentUserBrain.idfTotalDocuments
            resetSessionInternal()
            isInitialized = true
        }
    }

    private val cardSubjects by lazy { NeuroCardSubjects(tokenizer) }
    private val liveBackfilled =
        java.util.concurrent.atomic
            .AtomicBoolean(false)

    /**
     * With following live interests on and too few plays kept to judge by, takes them from [recent]:
     * without this the switch would do nothing until [NeuroLiveInterests.MIN_PLAYS] more videos were played.
     * Kept titles an earlier table read are read again from it too. [recent] is read at most once per process.
     */
    internal suspend fun backfillLivePlays(recent: suspend () -> List<LiveTitlePlay>) {
        if (!isFollowingLive() || isLearningPaused()) return
        // Before the engine has read what it kept, no plays would read as none kept.
        initialize()
        val outdated = contentStore.titlesOutdated
        if (!outdated && contentStore.plays().size >= NeuroLiveInterests.MIN_PLAYS) return
        if (!liveBackfilled.compareAndSet(false, true)) return
        try {
            val history = recent()
            withContext(Dispatchers.Default) {
                if (outdated) liveTitles.reread(history)
                if (contentStore.plays().size < NeuroLiveInterests.MIN_PLAYS) liveTitles.backfill(history)
            }
            scheduleDebouncedSave(bookkeeping = true)
        } catch (e: CancellationException) {
            liveBackfilled.set(false)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Live plays could not be read from the watch history", e)
        }
    }

    private val lengths = NeuroLengthBandSource()

    /** Learns the lengths the viewer watches from [recent], their latest plays ([NeuroLengthBand]). */
    internal suspend fun syncLengthBand(recent: suspend () -> List<NeuroLengthBand.Play>) {
        if (!isLearningPaused()) lengths.sync(recent)
    }

    internal fun lengthBand(): NeuroLengthBand = lengths.band

    private val discovery by lazy {
        NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, tokenizer)
    }

    private val deepFlowBookkeeping = NeuroDeepFlowHousekeeping()

    // ── Concurrency ──
    private val brainMutex = Mutex()
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val aheadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pendingSaveJob: Job? = null

    // Feature vector cache (LRU)
    private val featureCache =
        object : LinkedHashMap<String, ContentVector>(
            200,
            0.75f,
            true,
        ) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ContentVector>?): Boolean = size > FEATURE_CACHE_MAX
        }

    // Session tracking
    private var sessionStartTime: Long = System.currentTimeMillis()
    private var sessionVideoCount: Int = 0

    // Discovery tree depth: 0 on refresh, +1 per load-more regeneration —
    // each round digs one level deeper into every cluster's branches.
    private var discoveryRound: Int = 0

    // Channels passively profiled from upload titles this session (once each).
    private val passiveProfiledChannels = HashSet<String>()
    private val sessionTopicHistory = mutableListOf<String>()
    private val recentInteractions = mutableListOf<MomentumEntry>()

    // IDF tracking — persisted in brain state
    private var idfWordFrequency = mutableMapOf<String, Int>()
    private var idfTotalDocuments = 0

    // Videos counted as documents this session. With the persisted watch history, one video is one
    // document however often it is opened, watched and liked, so it cannot promote its own pairs (#907).
    private val countedDocuments =
        object : LinkedHashMap<String, Unit>(COUNTED_DOCUMENTS_MAX + 50, 0.75f, false) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?): Boolean = size > COUNTED_DOCUMENTS_MAX
        }

    // Impression cache
    private val impressionCache =
        object : LinkedHashMap<String, ImpressionEntry>(
            NeuroScoring.IMPRESSION_CACHE_MAX + 50,
            0.75f,
            true,
        ) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImpressionEntry>?): Boolean =
                size > NeuroScoring.IMPRESSION_CACHE_MAX
        }

    // Watch history
    private val watchHistory =
        LinkedHashMap<String, WatchEntry>(
            NeuroScoring.WATCH_HISTORY_MAX + 50,
            0.75f,
            true,
        )

    private var currentUserBrain: UserBrain = UserBrain()

    /** The AI channel list's current matcher, set once at app start (see FlowApplication). */
    @Volatile
    var aiListMatcher: () -> AiListMatcher = { AiListMatcher.NONE }

    /** The "Hide members-only videos" switch, set once at app start like [aiListMatcher]. */
    @Volatile
    var hidesMembersOnly: () -> Boolean = { false }

    @Volatile
    private var isInitialized = false

    /**
     * Every read and write of the brain goes through here. A caller that reaches the engine before
     * [initialize] would otherwise read the empty default brain, or save it over the persisted one.
     */
    @OptIn(ExperimentalContracts::class)
    private suspend inline fun <T> withBrainLock(action: () -> T): T {
        contract { callsInPlace(action, InvocationKind.EXACTLY_ONCE) }
        if (!isInitialized) initialize()
        return brainMutex.withLock(action = action)
    }

    // =================================================
    // PUBLIC API
    // =================================================

    suspend fun initialize() {
        brainMutex.withLock {
            if (isInitialized) return

            // Off the caller's thread: a cold start calls this from the main thread too (#1301).
            traced(TRACE_INIT) {
                withContext(Dispatchers.Default) {
                    val stores = listOf(async { contentStore.load() }, async { categoryStore.load() }, async { coWatchStore.load() })
                    val loaded = storage.load()
                    if (loaded != null) {
                        currentUserBrain = loaded
                    } else if (!storage.hasSavedBrain()) {
                        // Only a first start migrates: once a brain is saved, an empty one is a reset one (#907).
                        storage.migrateLegacy()?.let { migrated ->
                            currentUserBrain = migrated
                            Log.i(TAG, "Migrated an earlier brain")
                        }
                        storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
                    }
                    storage.deleteOldBrainFiles()

                    currentUserBrain = withLanguageProfile(currentUserBrain)
                    readAhead(tokenizer::readTablesAhead)
                    val maintained = runMaintenanceIfNeeded(currentUserBrain)
                    if (maintained !== currentUserBrain) {
                        if (currentUserBrain.schemaVersion < NeuroMaintenance.KEY_SPEC_2_SCHEMA_VERSION) {
                            storage.keepCopyBeforeMigration(currentUserBrain, NeuroMaintenance.KEY_SPEC_2_SCHEMA_VERSION)
                        } else if (currentUserBrain.schemaVersion < NeuroMaintenance.KEY_SPEC_3_SCHEMA_VERSION) {
                            storage.keepCopyBeforeMigration(currentUserBrain, NeuroMaintenance.KEY_SPEC_3_SCHEMA_VERSION)
                        }
                        currentUserBrain = maintained
                        storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
                    }

                    idfWordFrequency = currentUserBrain.idfWordFrequency.toMutableMap()
                    idfTotalDocuments = currentUserBrain.idfTotalDocuments

                    // Picks made before spellings were kept still read as chosen ("R&B", never "Rnb").
                    val unspelled =
                        currentUserBrain.preferredTopics.filter { label ->
                            tokenizer.keysOf(label).any {
                                it !in
                                    currentUserBrain.displayForms
                            }
                        }
                    if (unspelled.isNotEmpty()) {
                        currentUserBrain = currentUserBrain.copy(displayForms = withPickSpellings(currentUserBrain.displayForms, unspelled))
                    }

                    currentUserBrain.watchHistoryMap.forEach { (id, pct) ->
                        watchHistory[id] = WatchEntry(pct, System.currentTimeMillis())
                    }
                    stores.awaitAll()
                    followSubjects()
                }
            }
            appContext.registerComponentCallbacks(trimCallbacks)

            resetSessionInternal()
            isInitialized = true
        }
    }

    fun shutdown() {
        pendingSaveJob?.cancel()
        saveScope.cancel()
        aheadScope.cancel()
        appContext.unregisterComponentCallbacks(trimCallbacks)
    }

    /**
     * Reads a table its first user would wait for, beside what the engine is doing. A read that fails
     * here is left to that first user, which reads it again.
     */
    private fun readAhead(read: () -> Unit) {
        aheadScope.launch {
            try {
                read()
            } catch (e: Exception) {
                Log.d(TAG, "Table not read ahead: ${e.message}")
            }
        }
    }

    /** [brain] with a language profile and key language, the app language the first time; the tokenizer follows them. */
    private fun withLanguageProfile(brain: UserBrain): UserBrain {
        val profile = brain.languageProfile ?: NeuroLanguages.normalize(Locale.getDefault().language)
        val keyLanguage = brain.keyLanguage ?: profile
        tokenizer.languageProfile = profile
        tokenizer.keyLanguage = keyLanguage
        return if (brain.languageProfile == profile && brain.keyLanguage == keyLanguage) {
            brain
        } else {
            brain.copy(languageProfile = profile, keyLanguage = keyLanguage)
        }
    }

    /** The language this brain's keys are stemmed for ([UserBrain.keyLanguage]). */
    internal suspend fun keyLanguage(): String {
        initialize()
        return tokenizer.keyLanguage
    }

    /** How this brain reads a stored key, so sync reads a peer's keys the same way ([NeuroKeyMigration.keyFunction]). */
    internal suspend fun topicKeyFunction(): (String) -> List<String> {
        initialize()
        return NeuroKeyMigration.keyFunction(tokenizer)
    }

    /** One-time brain maintenance, see NeuroMaintenance for the rationale. */
    private fun runMaintenanceIfNeeded(brain: UserBrain): UserBrain {
        val kept =
            NeuroForgotten.scrub(
                NeuroBlockedKeys.scrub(
                    NeuroPlaceholders.withoutPlaceholderChannels(NeuroMaintenance.runIfNeeded(brain, tokenizer)),
                    tokenizer,
                ),
            )
        val forms = NeuroDisplayForms.repaired(kept.displayForms, tokenizer)
        val updated = if (forms === kept.displayForms) kept else kept.copy(displayForms = forms)
        if (updated !== brain) {
            Log.i(
                TAG,
                "Brain maintenance: topics ${brain.globalVector.topics.size} → " +
                    "${updated.globalVector.topics.size}, affinities ${brain.topicAffinities.size} → " +
                    "${updated.topicAffinities.size}",
            )
        }
        return updated
    }

    suspend fun getBrainSnapshot(): UserBrain = withBrainLock { currentUserBrain }

    /** The brain as its export writes it, plus the device-local stores ranking reads. */
    internal suspend fun diagnosticState(): NeuroDiagnosticState {
        val brain = withBrainLock { deepFlowBookkeeping.persistable(currentUserBrain) }
        return NeuroDiagnosticState(
            brain = Json.encodeToJsonElement(with(storage) { brain.toSerializable() }),
            categories = categoryStore.index(),
            coWatch = coWatchStore.index(),
        )
    }

    /** The brain as saved: during Deep Flow, without that session's bookkeeping. */
    suspend fun getSavedBrainSnapshot(): UserBrain = withBrainLock { deepFlowBookkeeping.persistable(currentUserBrain) }

    /** Lines the bookkeeping up with Deep Flow before it is written. Call under brainMutex. */
    private fun syncBookkeeping(deepFlowActive: Boolean) {
        currentUserBrain = deepFlowBookkeeping.beforeWrite(currentUserBrain, deepFlowActive)
    }

    private fun clustersOf(brain: UserBrain): List<NeuroClusters.TopicCluster> =
        NeuroClusters.buildClusters(
            topicScores = brain.interests.topics,
            affinities = brain.topicAffinities,
            channelTopicProfiles = brain.channelTopicProfiles,
            categories = NeuroTopicCatalog.TOPIC_CATEGORIES,
            normalizeLemma = tokenizer::keyOf,
            tagAffinities = brain.tagAffinities,
            channelEdges = coWatchEdges(brain),
            contextGroups = contextGroupsOf(brain),
        )

    /** Home's interest chips, kept stable across loads by [InterestChips.stable]. */
    suspend fun interestChips(now: Long): List<InterestChip> =
        withContext(Dispatchers.Default) {
            val brain = getBrainSnapshot()
            val clusters = clustersOf(brain)
            val picks = pickKeys(brain)
            val hasEvidence = { cluster: NeuroClusters.TopicCluster ->
                cluster.topics.size >= 2 ||
                    cluster.topics.any { it in picks } ||
                    brain.topicEvidence[cluster.representative]?.let {
                        it.watchSignals >= 2 || it.explicitSignals > 0 ||
                            it.positiveScore >= 1.2
                    } ==
                    true
            }
            val categoryOf = { cluster: NeuroClusters.TopicCluster ->
                NeuroCategories.clusterCategory(cluster.topics, brain.channelTopicProfiles, categoryStore::categoryOf)
            }
            val groups = InterestChips.groups(clusters, hasEvidence, NeuroCategories.wholeTaste(brain.categoryAffinity), categoryOf)
            val set = InterestChips.stable(brain.interestChips, groups, now)
            if (set != brain.interestChips) {
                val deepFlow = isLearningPaused()
                withBrainLock {
                    syncBookkeeping(deepFlow)
                    currentUserBrain = currentUserBrain.copy(interestChips = set)
                    scheduleDebouncedSave(bookkeeping = true)
                }
            }
            val names = groupNaming(brain)?.let { naming -> groupNames(brain, clusters, naming, picks) }.orEmpty()
            InterestChips.chips(
                set,
                groups,
                brain.displayForms,
                tokenizer::specificity,
                labelOf = { cluster -> names[cluster.representative] },
                evidenceOf = { key -> brain.topicEvidence[key]?.let { it.watchSignals + it.explicitSignals } ?: 0 },
            )
        }

    /** What title reading knows to name the viewer's groups with; none while it taught no subject. */
    internal suspend fun groupNaming(brain: UserBrain): InterestGroupNaming? {
        val known = subjectKeys().takeIf { it.isNotEmpty() } ?: return null
        return InterestGroupNaming(
            known,
            watchedVideos(),
            pickKeysByLabel(brain).flatMap { (label, keys) -> keys.map { it to label } }.toMap(),
            pickOver = { topics -> pickOver(topics, brain) },
            bound = boundWords(),
            channels = channelInterests().names.keys,
            unwitnessed = unwitnessedPhrases(),
        )
    }

    /** Each cluster's first name as Your taste lists it, by representative: learned, watched interests only. */
    private fun groupNames(
        brain: UserBrain,
        clusters: List<NeuroClusters.TopicCluster>,
        naming: InterestGroupNaming,
        picks: Set<String>,
    ): Map<String, String> {
        val weights = brain.interests.topics
        val listed =
            clusters.sortedByDescending { it.mass }.mapNotNull { cluster ->
                val members =
                    cluster.topics
                        .filter { key ->
                            (weights[key] ?: 0.0) > 0.0 && key !in brain.blockedTopics &&
                                NeuroScoring.stripDomainTag(key) !in picks &&
                                tokenizer.specificity(key) >= InterestGroupNaming.MEMBER_MIN_SPECIFICITY
                        }.sortedByDescending { weights.getValue(it) }
                if (members.none { (naming.watched[it] ?: 0) > 0 }) null else cluster.representative to members
            }
        return naming
            .firstNames(listed) { tokenizer.specificity(it) >= InterestChips.LABEL_MIN_SPECIFICITY }
            .mapValues { (_, key) -> naming.label(brain.displayForms, key) }
    }

    private val pendingRelated =
        object : LinkedHashMap<String, List<Video>>(PENDING_RELATED_MAX, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Video>>?): Boolean = size > PENDING_RELATED_MAX
        }

    /** Keeps [related], the list shown beside [videoId], until the viewer really watches or likes the video. */
    suspend fun noteRelated(
        videoId: String,
        related: List<Video>,
    ) {
        if (videoId.isBlank() || related.isEmpty()) return
        withBrainLock { pendingRelated[videoId] = related }
    }

    /** Records [related] for a [seed] from the viewer's history or likes; feed seeds teach nothing. */
    suspend fun noteRelatedOfWatched(
        seed: GraphSeedInput,
        related: List<Video>,
    ) {
        if (seed.source != GraphSeedSource.WATCH_HISTORY && seed.source != GraphSeedSource.LIKED) return
        if (isLearningPaused()) return
        withBrainLock { coWatchStore.record(seed.id, seed.channelId, related) }
    }

    /**
     * The related list of [video], an upload of a channel the viewer follows: which channels sit next
     * to the viewer's own, for [neighbourChannels]. Nothing is learned about the viewer's taste.
     */
    suspend fun noteRelatedOfFollowed(
        video: Video,
        related: List<Video>,
    ) {
        if (isLearningPaused()) return
        withBrainLock { coWatchStore.record(video.id, video.channelId, related) }
    }

    fun specificity(key: String): Double = tokenizer.specificity(key)

    /** The viewer's interests grouped as Home's chips and searches group them ([NeuroClusters]). */
    internal suspend fun interestClusters(brain: UserBrain): List<NeuroClusters.TopicCluster> =
        withContext(Dispatchers.Default) { clustersOf(brain) }

    /** The names co-watch has seen the channels of its related lists under. */
    suspend fun coWatchChannelNames(): Map<String, String> = withBrainLock { coWatchStore.channelNames() }

    /** Videos whose related list co-watch already holds. */
    suspend fun coWatchSourceIds(): Set<String> = withBrainLock { coWatchStore.index().sources.keys }

    /** Channels several of the viewer's followed or watched channels sit next to ([NeighbourChannels]). */
    internal suspend fun neighbourChannels(
        subscribed: Set<String>,
        now: Long = System.currentTimeMillis(),
    ): List<NeighbourChannels.Neighbour> =
        withBrainLock {
            val brain = currentUserBrain
            val suppressionCutoff = now - (CHANNEL_SUPPRESSION_DAYS * 24 * 60 * 60 * 1000L)
            val anchors = subscribed + brain.channelScores.keys.filter { isWatchedChannel(brain, it) }
            NeighbourChannels.neighbours(
                coWatchStore.sources(),
                anchors,
                excluded = { channel ->
                    channel in brain.blockedChannels ||
                        (brain.suppressedChannels[channel] ?: 0L) > suppressionCutoff ||
                        (brain.channelScores[channel] ?: NEUTRAL_CHANNEL_SCORE) < NEUTRAL_CHANNEL_SCORE
                },
                now,
            )
        }

    /** Confirmed pairs of channels watched together, a channel counting as watched once a watch raised its score. */
    private fun coWatchEdges(
        brain: UserBrain,
        now: Long = System.currentTimeMillis(),
    ): Map<String, Double> = NeuroCoWatchStore.edges(coWatchStore.sources(), { isWatchedChannel(brain, it) }, now)

    private fun isWatchedChannel(
        brain: UserBrain,
        channelId: String,
    ) = (brain.channelScores[channelId] ?: 0.0) > NEUTRAL_CHANNEL_SCORE

    /** Ids of [videos] from channels known to post in a category other than [category]. */
    fun outsideCategory(
        videos: List<Video>,
        category: String,
    ): Set<String> =
        videos
            .filter { video ->
                val known = NeuroCategories.idOf(video.category) ?: categoryStore.categoryOf(video.channelId)?.id
                known != null && known != category
            }.mapTo(HashSet()) { it.id }

    suspend fun explorationQueries(limit: Int): List<String> =
        withContext(Dispatchers.Default) { discovery.explorationQueries(getBrainSnapshot(), limit) }

    /** Ids of [videos] that match something the viewer has rejected repeatedly. */
    suspend fun rejectedByPattern(videos: List<Video>): Set<String> =
        withContext(Dispatchers.Default) {
            val brain = getBrainSnapshot()
            if (brain.rejectionPatterns.isEmpty()) return@withContext emptySet()
            val idf = takeIdfSnapshotSafe()
            val now = System.currentTimeMillis()
            videos
                .filter { NeuroScoring.calculateRejectionPatternPenalty(getOrExtractFeatures(it, idf), brain.rejectionPatterns, now) < 1.0 }
                .mapTo(HashSet()) { it.id }
        }

    /** How close each video is to the viewer's long-term taste, 0..1, without the feed's penalties. */
    suspend fun tasteAffinity(videos: List<Video>): Map<String, Double> =
        withContext(Dispatchers.Default) {
            val brain = getBrainSnapshot()
            val global = NeuroVectorMath.PreparedVector(brain.globalVector)
            val idf = takeIdfSnapshotSafe()
            val picks = pickKeys(brain)
            videos.associate {
                it.id to
                    NeuroVectorMath.calculateCosineSimilarity(
                        global,
                        inContext(it, getOrExtractFeatures(it, idf), picks),
                        lengths.band.fitOf(it),
                    )
            }
        }

    /** The interest cluster each video belongs to, by its strongest topic; unknown topics are their own key. */
    suspend fun clusterKeys(videos: List<Video>): Map<String, String> =
        withContext(Dispatchers.Default) {
            val brain = getBrainSnapshot()
            val communityOf =
                clustersOf(brain)
                    .flatMap { cluster -> cluster.topics.map { it to cluster.representative } }
                    .toMap()
            val idf = takeIdfSnapshotSafe()
            videos.associate { video ->
                val primary =
                    getOrExtractFeatures(video, idf)
                        .topics
                        .maxByOrNull { it.value }
                        ?.key
                        ?.let(NeuroScoring::stripDomainTag)
                        .orEmpty()
                video.id to (communityOf[primary] ?: primary.ifEmpty { video.channelId })
            }
        }

    /** Each video's strongest topic, the one the diversity pass counts; a title that yields no topic has none. */
    suspend fun primaryTopics(videos: List<Video>): Map<String, String> =
        withContext(Dispatchers.Default) {
            val idf = takeIdfSnapshotSafe()
            videos
                .mapNotNull { video ->
                    getOrExtractFeatures(video, idf)
                        .topics
                        .maxByOrNull { it.value }
                        ?.key
                        ?.let { video.id to NeuroScoring.stripDomainTag(it) }
                }.toMap()
        }

    /** [ranked] with its places shared between the viewer's lasting interests ([NeuroInterestShare]). */
    suspend fun shareByInterest(ranked: List<Video>): List<Video> =
        withContext(Dispatchers.Default) {
            val clusters = clustersOf(getBrainSnapshot())
            val weights = NeuroInterestShare.weights(clusters)
            if (weights.size < 2) return@withContext ranked
            val groupByTopic =
                clusters
                    .filter { it.representative in weights }
                    .flatMap { c ->
                        c.topics.map { it to c.representative }
                    }.toMap()
            val idf = takeIdfSnapshotSafe()
            NeuroInterestShare.interleave(
                ranked,
                weights,
            ) { NeuroInterestShare.groupOf(getOrExtractFeatures(it, idf).topics, groupByTopic) }
        }

    /** A short-lived nudge, such as opening an interest chip: session topics only, never long-term taste. */
    suspend fun noteSessionTopics(topics: List<String>) {
        withBrainLock {
            sessionTopicHistory += topics
            while (sessionTopicHistory.size > SESSION_TOPIC_HISTORY_MAX) sessionTopicHistory.removeAt(0)
        }
    }

    /**
     * Updates the channel memory, saving on the [bookkeeping] delay or as promptly as learning.
     */
    suspend fun updateChannelMemory(
        bookkeeping: Boolean,
        transform: (ChannelMemoryState) -> ChannelMemoryState,
    ) {
        withBrainLock {
            currentUserBrain = currentUserBrain.copy(channelMemory = transform(currentUserBrain.channelMemory))
            scheduleDebouncedSave(bookkeeping = bookkeeping)
        }
    }

    /** Forgets what was learned; what the viewer chose to hide stays hidden. */
    suspend fun resetBrain() {
        withBrainLock {
            currentUserBrain = withLanguageProfile(currentUserBrain.keepingHiddenContent().copy(languageProfile = null, keyLanguage = null))
            deepFlowBookkeeping.forget()
            featureCache.clear()
            idfWordFrequency.clear()
            idfTotalDocuments = 0
            countedDocuments.clear()
            impressionCache.clear()
            watchHistory.clear()
            resetSessionInternal()
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            storage.deleteOldBrainFiles()
            storage.deleteCopiesBeforeMigration()
            contentStore.clear()
            followSubjects()
            categoryStore.clear()
            coWatchStore.clear()
            pendingRelated.clear()
        }
    }

    suspend fun resetSession() {
        withBrainLock {
            resetSessionInternal()
        }
    }

    private fun resetSessionInternal() {
        sessionStartTime = System.currentTimeMillis()
        sessionVideoCount = 0
        sessionTopicHistory.clear()
        impressionCache.clear()
        recentInteractions.clear()
        discoveryRound = 0
        passiveProfiledChannels.clear()
    }

    fun getSessionDurationMinutes(): Long = (System.currentTimeMillis() - sessionStartTime) / 60_000L

    private val saveLock = Any()
    private var pendingSaveIsLearning = false

    /**
     * Saves the brain once events stop arriving. A learning event saves after [SAVE_DEBOUNCE_MS];
     * bookkeeping waits [BOOKKEEPING_SAVE_DEBOUNCE_MS] and never postpones a learning save already
     * pending, which writes the bookkeeping too. The whole brain is re-encoded on every save.
     */
    private fun scheduleDebouncedSave(bookkeeping: Boolean = false) {
        synchronized(saveLock) {
            val pending = pendingSaveJob
            if (bookkeeping && pending?.isActive == true && pendingSaveIsLearning) return
            pending?.cancel()
            pendingSaveIsLearning = !bookkeeping
            pendingSaveJob = launchSave(if (bookkeeping) BOOKKEEPING_SAVE_DEBOUNCE_MS else SAVE_DEBOUNCE_MS)
        }
    }

    /** Writes a pending save now: the app is leaving the screen and may not come back to finish it. */
    private fun flushPendingSave() {
        synchronized(saveLock) {
            val pending = pendingSaveJob ?: return
            if (!pending.isActive) return
            pending.cancel()
            pendingSaveJob = launchSave(0L)
        }
    }

    /**
     * Waits for interactions still being learned, then writes a pending save now, before a profile switch restarts
     * the process. Interactions are learned first because each one can schedule its own save.
     */
    suspend fun awaitWrites() {
        saveScope.coroutineContext.job.children
            .filter { it !== pendingSaveJob }
            .toList()
            .joinAll()
        flushPendingSave()
        pendingSaveJob?.join()
    }

    private fun launchSave(delayMs: Long): Job =
        saveScope.launch {
            delay(delayMs)
            brainMutex.withLock {
                storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            }
            contentStore.persistIfDirty()
            categoryStore.persistIfDirty()
            coWatchStore.persistIfDirty()
        }

    private val trimCallbacks =
        object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) flushPendingSave()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = flushPendingSave()
        }

    // =================================================
    // BLOCKED TOPICS & CHANNELS API
    // =================================================

    suspend fun getBlockedTopics(): Set<String> = withBrainLock { currentUserBrain.blockedTopics }

    /** Whether a block hides [topic], whole or in part: picked all the same, that part of it is neither learned nor shown. */
    suspend fun isTopicBlocked(topic: String): Boolean =
        withBrainLock { tokenizer.keysOf(topic.trim()).any(blockedKeys(currentUserBrain)::holds) }

    /**
     * Removes the interests under [keys]: what was learned for them is dropped and stays out until a
     * later watch teaches it again ([NeuroForgotten]). The viewer's picks and blocked topics are not touched.
     */
    suspend fun forgetTopics(keys: Collection<String>) {
        val removed = keys.mapTo(HashSet()) { NeuroScoring.stripDomainTag(it) }.apply { remove("") }
        if (removed.isEmpty()) return
        withBrainLock {
            currentUserBrain = NeuroForgotten.forget(currentUserBrain, removed, System.currentTimeMillis())
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    /**
     * [vector] as this interaction may teach it: a topic the viewer removed is learned again only
     * by a watch, like or save that came after they removed it.
     */
    private suspend fun withoutForgotten(
        vector: ContentVector,
        interactionType: InteractionType,
        percentWatched: Float,
    ): ContentVector {
        val forgotten = currentUserBrain.forgottenTopics
        if (forgotten.isEmpty()) return vector
        val counts =
            interactionType == InteractionType.LIKED || interactionType == InteractionType.SAVED ||
                (interactionType == InteractionType.WATCHED && percentWatched >= NeuroSubjects.WATCHED_SHARE)
        val learned = NeuroForgotten.learning(vector.topics, forgotten, learningNow(), counts)
        if (learned.relearned.isNotEmpty()) {
            withBrainLock {
                currentUserBrain =
                    currentUserBrain.copy(
                        forgottenTopics = currentUserBrain.forgottenTopics - learned.relearned,
                    )
            }
        }
        return if (learned.topics.size == vector.topics.size) vector else vector.copy(topics = learned.topics)
    }

    suspend fun addBlockedTopic(topic: String) {
        val normalized = tokenizer.fold(topic).trim()
        if (normalized.isBlank()) return
        withBrainLock {
            val lemma = tokenizer.keyOf(normalized)

            val scrubbed =
                scrubTopicFromVector(
                    currentUserBrain.globalVector,
                    lemma,
                    normalized,
                )
            val scrubbedTimeVectors =
                currentUserBrain.timeVectors
                    .mapValues { (_, vector) ->
                        scrubTopicFromVector(vector, lemma, normalized)
                    }

            val cleanedPreferred =
                currentUserBrain.preferredTopics
                    .filter { it.lowercase() != normalized }
                    .toSet()

            currentUserBrain =
                currentUserBrain.copy(
                    blockedTopics = currentUserBrain.blockedTopics + normalized,
                    globalVector = scrubbed,
                    recentVector = scrubTopicFromVector(currentUserBrain.recentVector, lemma, normalized),
                    timeVectors = scrubbedTimeVectors,
                    preferredTopics = cleanedPreferred,
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    @Volatile
    private var blockedKeysRead: Pair<Set<String>, NeuroBlockedKeys>? = null

    /** [brain]'s blocked keys, read again only when its blocked topics changed. */
    internal fun blockedKeys(brain: UserBrain): NeuroBlockedKeys {
        blockedKeysRead?.let { (blocked, keys) -> if (blocked === brain.blockedTopics) return keys }
        return NeuroBlockedKeys.of(brain, tokenizer).also { blockedKeysRead = brain.blockedTopics to it }
    }

    private fun scrubTopicFromVector(
        vector: ContentVector,
        lemma: String,
        raw: String,
    ): ContentVector {
        val cleaned =
            vector.topics.filter { (key, _) ->
                !key.contains(lemma) && !key.contains(raw)
            }
        return vector.copy(topics = cleaned)
    }

    suspend fun removeBlockedTopic(topic: String) {
        withBrainLock {
            currentUserBrain =
                currentUserBrain.copy(
                    blockedTopics =
                        currentUserBrain.blockedTopics -
                            topic.lowercase(),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    suspend fun getBlockedChannels(): Set<String> = withBrainLock { currentUserBrain.blockedChannels }

    suspend fun blockChannel(channelId: String) {
        if (channelId.isBlank()) return
        withBrainLock {
            val cleanedScores =
                currentUserBrain.channelScores
                    .toMutableMap()
            cleanedScores.remove(channelId)

            currentUserBrain =
                currentUserBrain.copy(
                    blockedChannels =
                        currentUserBrain.blockedChannels +
                            channelId,
                    channelScores = cleanedScores,
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    suspend fun unblockChannel(channelId: String) {
        withBrainLock {
            currentUserBrain =
                currentUserBrain.copy(
                    blockedChannels = currentUserBrain.blockedChannels - channelId,
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    // =================================================
    // ONBOARDING & PREFERRED TOPICS
    // =================================================

    suspend fun needsOnboarding(): Boolean =
        withBrainLock {
            !currentUserBrain.hasCompletedOnboarding &&
                currentUserBrain.totalInteractions < 5 &&
                currentUserBrain.preferredTopics.isEmpty()
        }

    suspend fun hasCompletedOnboarding(): Boolean = withBrainLock { currentUserBrain.hasCompletedOnboarding }

    suspend fun getPreferredTopics(): Set<String> = withBrainLock { currentUserBrain.preferredTopics }

    suspend fun setPreferredTopics(topics: Set<String>) {
        withBrainLock {
            val newTopics = currentUserBrain.globalVector.topics.toMutableMap()
            topics.forEach { topic ->
                newTopics[tokenizer.keyOf(topic)] = PICK_WEIGHT
            }
            currentUserBrain =
                currentUserBrain.copy(
                    preferredTopics = topics,
                    globalVector =
                        currentUserBrain.globalVector.copy(
                            topics = newTopics,
                        ),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    suspend fun restoreContentPreferences(
        preferredTopics: Set<String>,
        blockedTopics: Set<String>,
        blockedChannels: Set<String>,
    ) {
        initialize()
        withBrainLock {
            val normalizedPreferred =
                preferredTopics
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toSet()
            val normalizedBlocked =
                blockedTopics
                    .map { tokenizer.keyOf(it) }
                    .filter { it.isNotBlank() }
                    .toSet()
            val newTopics = currentUserBrain.globalVector.topics.toMutableMap()
            val unwatched = unwatchedPickKeys(currentUserBrain.copy(preferredTopics = normalizedPreferred))
            normalizedPreferred.forEach { topic ->
                tokenizer.keysOf(topic).forEach { key -> newTopics[key] = maxOf(newTopics[key] ?: 0.0, plantedWeight(key, unwatched)) }
            }
            normalizedBlocked.forEach { topic -> newTopics.remove(topic) }

            currentUserBrain =
                currentUserBrain.copy(
                    preferredTopics =
                        normalizedPreferred
                            .filterNot {
                                tokenizer.keyOf(it) in normalizedBlocked
                            }.toSet(),
                    blockedTopics = normalizedBlocked,
                    blockedChannels = blockedChannels.filter { it.isNotBlank() }.toSet(),
                    globalVector = currentUserBrain.globalVector.copy(topics = newTopics),
                    hasCompletedOnboarding =
                        currentUserBrain.hasCompletedOnboarding ||
                            normalizedPreferred.isNotEmpty(),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    suspend fun addPreferredTopic(topic: String) {
        val normalized = topic.trim()
        if (normalized.isBlank()) return
        withBrainLock {
            val newTopics = currentUserBrain.globalVector.topics.toMutableMap()
            // A pick the viewer also blocked stays their pick and is not learned: the block is what they asked to see none of.
            val blocked = blockedKeys(currentUserBrain)
            val unwatched = unwatchedPickKeys(currentUserBrain.copy(preferredTopics = setOf(normalized)))
            tokenizer.keysOf(normalized).filterNot(blocked::holds).forEach { key ->
                newTopics[key] = maxOf(newTopics[key] ?: 0.0, plantedWeight(key, unwatched))
            }
            currentUserBrain =
                currentUserBrain.copy(
                    displayForms = withPickSpellings(currentUserBrain.displayForms, listOf(normalized)),
                    preferredTopics = currentUserBrain.preferredTopics + normalized,
                    forgottenTopics = currentUserBrain.forgottenTopics - tokenizer.keysOf(normalized).toSet(),
                    globalVector =
                        currentUserBrain.globalVector.copy(
                            topics = newTopics,
                        ),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    /** A pick is written as the viewer chose it ("Cooking"), even before any title writes it. */
    private fun withPickSpellings(
        forms: Map<String, DisplayForm>,
        labels: Collection<String>,
    ): Map<String, DisplayForm> =
        labels.fold(forms) { current, label ->
            val keys = tokenizer.keysOf(label)
            // A label that is one key is that key's spelling, words like "of" included ("Call of Duty").
            val spellings =
                keys.singleOrNull()?.let { key -> mapOf(key to label.trim()) } ?: NeuroDisplayForms.spellingsIn(label, keys, tokenizer)
            NeuroDisplayForms.record(current, spellings.filter { (key, spelling) -> key != spelling }) { true }
        }

    /** The keys the viewer's picks stand for, as titles key them. */
    fun pickKeys(brain: UserBrain): Set<String> = brain.preferredTopics.flatMapTo(HashSet(), tokenizer::keysOf)

    /** Each pick as the viewer chose it, with the keys titles give it. */
    fun pickKeysByLabel(brain: UserBrain): Map<String, List<String>> = brain.preferredTopics.associateWith(tokenizer::keysOf)

    /**
     * The keys of the picks nothing the viewer watched, liked or searched held, counted as Your
     * taste counts them; none until the watch history was read, when no pick can be told from another.
     */
    internal fun unwatchedPickKeys(brain: UserBrain): Set<String> {
        if (contentStore.watchedReadAt == 0L) return emptySet()
        val watched = watchedVideos()
        return pickKeysByLabel(brain)
            .values
            .filter { keys ->
                keys.none { key ->
                    (watched[key] ?: 0) > 0 || brain.topicEvidence[key]?.let { it.watchSignals + it.explicitSignals > 0 } == true
                }
            }.flatMapTo(HashSet()) { it }
    }

    private fun plantedWeight(
        key: String,
        unwatched: Set<String>,
    ): Double = if (key in unwatched) UNWATCHED_PICK_WEIGHT else PICK_WEIGHT

    /** [brain] with no never-watched pick above [UNWATCHED_PICK_WEIGHT]. */
    private fun unwatchedPicksBehind(brain: UserBrain): UserBrain {
        val unwatched = unwatchedPickKeys(brain).filter { (brain.globalVector.topics[it] ?: 0.0) > UNWATCHED_PICK_WEIGHT }
        if (unwatched.isEmpty()) return brain
        return brain.copy(
            globalVector =
                brain.globalVector.copy(
                    topics =
                        brain.globalVector.topics + unwatched.associateWith { UNWATCHED_PICK_WEIGHT },
                ),
        )
    }

    /** [topic] is a pick as the viewer typed it, or the key Your taste lists for it. */
    suspend fun removePreferredTopic(topic: String) {
        withBrainLock {
            currentUserBrain =
                currentUserBrain.copy(
                    preferredTopics =
                        currentUserBrain.preferredTopics.filterNot { label -> label == topic || topic in tokenizer.keysOf(label) }.toSet(),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
    }

    /** Plants [selectedTopics] as the viewer's picks, all alike: the order they were tapped in says nothing about them. */
    suspend fun completeOnboarding(selectedTopics: Set<String>) {
        withBrainLock {
            if (selectedTopics.isEmpty()) {
                currentUserBrain =
                    currentUserBrain.copy(
                        hasCompletedOnboarding = true,
                    )
                storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
                Log.i(TAG, "Onboarding completed without replacing existing topics")
                return
            }

            val blocked = blockedKeys(currentUserBrain)
            val newTopics = selectedTopics.flatMap(tokenizer::keysOf).filterNot(blocked::holds).associateWith { PICK_WEIGHT }

            // Picks are not linked to each other: unrelated picks must stay separate interests (#907).
            currentUserBrain =
                currentUserBrain.copy(
                    displayForms = withPickSpellings(currentUserBrain.displayForms, selectedTopics),
                    preferredTopics = selectedTopics,
                    globalVector =
                        currentUserBrain.globalVector.copy(
                            topics = newTopics,
                        ),
                    hasCompletedOnboarding = true,
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            Log.i(TAG, "Onboarding: ${selectedTopics.size} topics")
        }
    }

    private fun calculateTopicEvidenceSignal(
        interactionType: InteractionType,
        percentWatched: Float,
        isShort: Boolean,
    ): Double {
        val base =
            when (interactionType) {
                InteractionType.CLICK -> {
                    0.20
                }

                InteractionType.LIKED -> {
                    2.0
                }

                InteractionType.SAVED -> {
                    1.2
                }

                InteractionType.WATCHED -> {
                    when {
                        percentWatched >= NeuroScoring.WATCHED_THRESHOLD_FULL -> 1.5
                        percentWatched >= 0.40f -> 1.0
                        percentWatched >= NeuroScoring.WATCHED_THRESHOLD_SAMPLED -> 0.35
                        else -> 0.0
                    }
                }

                InteractionType.SKIPPED,
                InteractionType.DISLIKED,
                -> {
                    0.0
                }
            }
        return if (isShort) base * 0.35 else base
    }

    private fun updateTopicEvidence(
        current: Map<String, TopicEvidence>,
        videoVector: ContentVector,
        video: Video,
        signalScore: Double,
        isWatchSignal: Boolean,
        isExplicitSignal: Boolean,
    ): Map<String, TopicEvidence> {
        if (signalScore <= 0.0) return current

        val now = learningNow()
        val topics =
            videoVector.topics.entries
                .sortedByDescending { it.value }
                .take(NeuroEvidence.TOP_TOPICS)
                .map { NeuroScoring.stripDomainTag(it.key) }
                .filter(NeuroText::isTopicSized)
                .distinct()

        if (topics.isEmpty()) return current

        val updated = current.toMutableMap()
        topics.forEach { topic ->
            val existing = updated[topic]
            val nextVideoIds = cappedSet(existing?.videoIds.orEmpty(), video.id)
            val nextChannelIds =
                if (NeuroPlaceholders.namesChannel(video.channelId)) {
                    cappedSet(existing?.channelIds.orEmpty(), video.channelId)
                } else {
                    existing?.channelIds.orEmpty()
                }
            updated[topic] =
                TopicEvidence(
                    positiveSignals = (existing?.positiveSignals ?: 0) + 1,
                    watchSignals = (existing?.watchSignals ?: 0) + if (isWatchSignal) 1 else 0,
                    explicitSignals = (existing?.explicitSignals ?: 0) + if (isExplicitSignal) 1 else 0,
                    positiveScore = ((existing?.positiveScore ?: 0.0) + signalScore).coerceAtMost(TopicEvidence.MAX_SCORE),
                    videoIds = nextVideoIds,
                    channelIds = nextChannelIds,
                    firstSeenAt = existing?.firstSeenAt?.takeIf { it > 0L } ?: now,
                    lastSeenAt = now,
                )
        }

        return capEvidence(updated)
    }

    private fun isTurnedDown(videoVector: ContentVector): Boolean =
        NeuroScoring.calculateRejectionPatternPenalty(videoVector, currentUserBrain.rejectionPatterns, System.currentTimeMillis()) < 1.0

    // Cap evidence entries, keeping the strongest signal of either valence.
    private fun capEvidence(map: MutableMap<String, TopicEvidence>): Map<String, TopicEvidence> =
        if (map.size <= TOPIC_EVIDENCE_MAX_ENTRIES) {
            map
        } else {
            map.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, TopicEvidence>> {
                        it.value.positiveScore + it.value.negativeSignals
                    }.thenByDescending { it.value.lastSeenAt },
                ).take(TOPIC_EVIDENCE_MAX_ENTRIES)
                .associate { it.key to it.value }
        }

    // Records a negative signal against a video's primary topics (skip/dislike/not-interested).
    private fun bumpNegativeEvidence(
        current: Map<String, TopicEvidence>,
        videoVector: ContentVector,
    ): Map<String, TopicEvidence> {
        val topics =
            videoVector.topics.entries
                .sortedByDescending { it.value }
                .take(5)
                .map { NeuroScoring.stripDomainTag(it.key) }
                .filter(NeuroText::isTopicSized)
                .distinct()
        if (topics.isEmpty()) return current

        val now = System.currentTimeMillis()
        val updated = current.toMutableMap()
        topics.forEach { topic ->
            val existing = updated[topic]
            updated[topic] =
                (existing ?: TopicEvidence(firstSeenAt = now)).copy(
                    negativeSignals = (existing?.negativeSignals ?: 0) + 1,
                    lastSeenAt = now,
                )
        }
        return capEvidence(updated)
    }

    private fun cappedSet(
        existing: Set<String>,
        value: String,
    ): Set<String> {
        if (value.isBlank()) return existing
        if (value in existing) return existing
        return (existing.toList() + value).takeLast(TopicEvidence.MAX_IDS).toSet()
    }

    // =================================================
    // SUBSCRIPTION BOOTSTRAP
    // =================================================

    suspend fun bootstrapFromSubscriptions(channelNames: List<String>) {
        if (channelNames.isEmpty()) return

        withBrainLock {
            if (currentUserBrain.totalInteractions > 5 &&
                currentUserBrain.globalVector.topics.isNotEmpty()
            ) {
                Log.i(TAG, "Bootstrap skipped: brain already has learned data")
                return
            }

            val mentions = mutableMapOf<String, Int>()
            channelNames.forEach { name ->
                tokenizer.tokenize(name).forEach { token ->
                    mentions[token] = (mentions[token] ?: 0) + 1
                }
            }

            if (mentions.isEmpty()) {
                Log.i(TAG, "Bootstrap: no usable keywords from ${channelNames.size} channels")
                return
            }

            val topicWeights =
                mentions.mapValues { (_, count) ->
                    (count * SUBSCRIPTION_SEED_WEIGHT).coerceAtMost(SUBSCRIPTION_SEED_CAP)
                }

            val mergedTopics = currentUserBrain.globalVector.topics.toMutableMap()
            topicWeights.forEach { (key, weight) ->
                val existing = mergedTopics[key] ?: 0.0
                mergedTopics[key] = maxOf(existing, weight)
            }

            val topKeywords =
                mentions.entries
                    .sortedByDescending { it.value }
                    .take(15)
                    .map { it.key }

            val newAffinities = currentUserBrain.topicAffinities.toMutableMap()
            for (i in topKeywords.indices) {
                for (j in i + 1 until topKeywords.size) {
                    val key = NeuroScoring.makeAffinityKey(topKeywords[i], topKeywords[j])
                    val current = newAffinities[key] ?: 0.0
                    newAffinities[key] =
                        (current + 0.15)
                            .coerceAtMost(NeuroScoring.AFFINITY_MAX)
                }
            }

            // Channel-name words are inferred, so they never join preferredTopics: that set is the
            // person's own choice, never decays and anchors every refresh.
            currentUserBrain =
                currentUserBrain.copy(
                    globalVector =
                        currentUserBrain.globalVector.copy(
                            topics = mergedTopics,
                        ),
                    topicAffinities = newAffinities,
                    hasCompletedOnboarding = true,
                )

            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            Log.i(
                TAG,
                "Bootstrap: seeded ${topicWeights.size} topics from " +
                    "${channelNames.size} subscriptions " +
                    "(top: ${topKeywords.take(5).joinToString()})",
            )
        }
    }

    suspend fun bootstrapFromWatchHistory(videos: List<Video>) {
        if (videos.isEmpty()) return

        withBrainLock {
            val isMatureBrain =
                currentUserBrain.totalInteractions > 50 &&
                    currentUserBrain.globalVector.topics.size > 10
            val historyLearningRate = if (isMatureBrain) 0.015 else 0.035

            val idfSnapshot = takeIdfSnapshot()
            var updatedBrain = currentUserBrain
            val blockedKeys = blockedKeys(currentUserBrain)

            val maxToProcess = 500

            val perChannelCounts = mutableMapOf<String, Int>()
            val toProcess =
                videos
                    .asSequence()
                    .filter { it.id.isNotBlank() && it.title.isNotBlank() && !NeuroPlaceholders.isDeviceFile(it.id) }
                    .distinctBy { it.id }
                    .sortedByDescending { it.timestamp }
                    .filter { video ->
                        val channelKey = video.channelId.ifBlank { video.channelName }
                        if (channelKey.isBlank()) return@filter true
                        val count = perChannelCounts[channelKey] ?: 0
                        if (count >= 20) {
                            false
                        } else {
                            perChannelCounts[channelKey] = count + 1
                            true
                        }
                    }.take(maxToProcess)
                    .toList()

            toProcess.forEachIndexed { index, video ->
                val titleVector = tokenizer.extractFeatures(video, idfSnapshot)
                val videoVector = blockedKeys.strip(titleVector)
                val indexDecay = 1.0 - (index.toDouble() / maxToProcess * 0.4)
                val effectiveRate = historyLearningRate * indexDecay.coerceIn(0.6, 1.0)

                val newGlobal =
                    NeuroVectorMath.learn(
                        updatedBrain.globalVector,
                        videoVector,
                        effectiveRate / NeuroVectorMath.DECAY_REFERENCE_RATE,
                        NeuroVectorMath.LONG_TERM,
                        effectiveRate,
                        pickKeys(updatedBrain),
                    )

                val currentChScore = updatedBrain.channelScores[video.channelId] ?: 0.5
                val newChScore = (currentChScore * 0.95) + (1.0 * 0.05)
                val newChannelScores =
                    if (NeuroPlaceholders.namesChannel(video.channelId)) {
                        updatedBrain.channelScores + (video.channelId to newChScore)
                    } else {
                        updatedBrain.channelScores
                    }

                var newAffinities = updatedBrain.topicAffinities
                val topTopics =
                    videoVector.topics.entries
                        .sortedByDescending { it.value }
                        .take(3)
                        .map { it.key }
                if (topTopics.size >= 2) {
                    val mutableAffinities = newAffinities.toMutableMap()
                    for (i in topTopics.indices) {
                        for (j in i + 1 until topTopics.size) {
                            val key = NeuroScoring.makeAffinityKey(topTopics[i], topTopics[j])
                            val current = mutableAffinities[key] ?: 0.0
                            mutableAffinities[key] =
                                (current + 0.01)
                                    .coerceAtMost(NeuroScoring.AFFINITY_MAX)
                        }
                    }
                    newAffinities = mutableAffinities
                }

                val newTopicEvidence =
                    updateTopicEvidence(
                        updatedBrain.topicEvidence,
                        videoVector,
                        video,
                        signalScore = 0.25,
                        isWatchSignal = false,
                        isExplicitSignal = false,
                    )

                countDocument(video.id) { tokenizer.documentTerms(video, titleVector) }

                updatedBrain =
                    updatedBrain.copy(
                        globalVector = newGlobal,
                        channelScores = newChannelScores,
                        topicAffinities = newAffinities,
                        topicEvidence = newTopicEvidence,
                    )
            }

            toProcess.forEach { video ->
                watchHistory[video.id] = WatchEntry(0.5f, System.currentTimeMillis())
            }

            currentUserBrain =
                updatedBrain.copy(
                    totalInteractions =
                        updatedBrain.totalInteractions +
                            toProcess.size.coerceAtMost(HISTORY_BOOTSTRAP_MAX_INTERACTIONS),
                    idfWordFrequency = idfWordFrequency.toMap(),
                    idfTotalDocuments = idfTotalDocuments,
                    watchHistoryMap = watchHistory.mapValues { it.value.percentWatched },
                    hasCompletedOnboarding = true,
                )
            // An imported history is watching from before: it does not bring back what the viewer removed.
            currentUserBrain = NeuroForgotten.scrub(currentUserBrain)

            compactIdfIfNeeded()

            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            featureCache.clear()

            Log.i(
                TAG,
                "History bootstrap: processed ${toProcess.size} videos, " +
                    "${updatedBrain.globalVector.topics.size} topics learned",
            )
        }
    }

    // Periodic IDF maintenance: halve aged counts and cap the distinct vocabulary.

    private fun isDocumentCounted(videoId: String): Boolean = videoId in watchHistory || videoId in countedDocuments

    /** Counts [terms] as one more document, unless [videoId] already counted as one. */
    private inline fun countDocument(
        videoId: String,
        terms: () -> Collection<String>,
    ): Boolean {
        if (videoId.isNotBlank()) {
            if (isDocumentCounted(videoId)) return false
            countedDocuments[videoId] = Unit
        }
        terms().forEach { term -> idfWordFrequency[term] = (idfWordFrequency[term] ?: 0) + 1 }
        idfTotalDocuments++
        return true
    }

    private fun compactIdfIfNeeded() {
        if (idfTotalDocuments > 10000) {
            idfWordFrequency.replaceAll { _, v -> v / 2 }
            idfWordFrequency.entries.removeAll { it.value <= 0 }
            idfTotalDocuments /= 2
        }
        NeuroScoring.capIdfVocabulary(idfWordFrequency)
    }

    suspend fun markNotInterested(video: Video): BrainRevision {
        val videoVector = getOrExtractFeatures(video, takeIdfSnapshotSafe())
        val heldAgainst = !video.isShort && isFollowingLive()
        if (heldAgainst) {
            liveTitles.turnedDown(video, System.currentTimeMillis())
            contentStore.persistIfDirty()
        }

        return withBrainLock {
            val before = currentUserBrain
            val now = System.currentTimeMillis()

            // 1. Hard-suppress this specific video
            val newSuppressedVideos = suppressVideo(currentUserBrain.suppressedVideoIds, video.id, now)

            // 2. Channel suppression — rolling, self-healing window. Inferred dislikes
            // never become a permanent block; only explicit blockChannel() does that,
            // so two mis-taps can no longer kill a channel forever.
            val newSuppressedChannels = currentUserBrain.suppressedChannels.toMutableMap()
            if (NeuroPlaceholders.namesChannel(video.channelId)) {
                newSuppressedChannels[video.channelId] = now
                if (newSuppressedChannels.size > MAX_SUPPRESSED_CHANNELS) {
                    val cutoff = now - (CHANNEL_SUPPRESSION_DAYS * 86_400_000L)
                    newSuppressedChannels.entries.removeAll { it.value < cutoff }
                }
            }

            // 3. Update rejection pattern memory BEFORE vector adjustment
            val updatedPatterns = NeuroScoring.recordRejection(currentUserBrain.rejectionPatterns, videoVector, now)

            // 4. Aggressive vector adjustment — scales with rejection count
            val aggressionFactor =
                NeuroScoring.getRejectionAggressionFactor(
                    videoVector,
                    updatedPatterns,
                    now,
                )
            val newGlobal = adjustVectorByRejection(currentUserBrain.globalVector, videoVector, aggressionFactor)
            val newRecent = adjustVectorByRejection(currentUserBrain.recentVector, videoVector, aggressionFactor)

            // 5. Channel score — scales with rejection aggression
            val newChannelScores = currentUserBrain.channelScores.toMutableMap()
            if (NeuroPlaceholders.namesChannel(video.channelId)) {
                val currentScore = newChannelScores[video.channelId] ?: 0.5
                newChannelScores[video.channelId] =
                    (currentScore * aggressionFactor).coerceAtLeast(0.01)
            }

            // 6. Time bucket adjustment
            val bucket = TimeBucket.current()
            val currentBucketVec = currentUserBrain.timeVectors[bucket] ?: ContentVector()
            val newBucketVec =
                NeuroVectorMath.adjustVector(
                    currentBucketVec,
                    videoVector,
                    NeuroScoring.NOT_INTERESTED_TIME_RATE,
                    pruneBelow = NeuroVectorMath.EVIDENCE_PRUNE_THRESHOLD,
                )

            currentUserBrain =
                currentUserBrain.copy(
                    globalVector = newGlobal,
                    recentVector = newRecent,
                    timeVectors = currentUserBrain.timeVectors + (bucket to newBucketVec),
                    channelScores = newChannelScores,
                    totalInteractions = currentUserBrain.totalInteractions + 1,
                    suppressedVideoIds = newSuppressedVideos,
                    suppressedChannels = newSuppressedChannels,
                    channelMemory = ChannelMemory.recordRejection(currentUserBrain.channelMemory, video.channelId, video.channelName, now),
                    rejectionPatterns = updatedPatterns,
                    topicEvidence = bumpNegativeEvidence(currentUserBrain.topicEvidence, videoVector),
                )
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
            BrainRevision(before, currentUserBrain, video.id.takeIf { heldAgainst })
        }
    }

    /** Cools the subject of [video] for a week without touching what the engine knows about the viewer (#1388). */
    suspend fun markRepetitive(video: Video): RepetitiveMark {
        val subject = cardSubjects.of(video.title) { NeuroCooldown.subjectOf(getOrExtractFeatures(video, takeIdfSnapshotSafe())) }
        val revision =
            withBrainLock {
                val before = currentUserBrain
                if (subject != null) {
                    currentUserBrain =
                        before.copy(cooledSubjects = NeuroCooldown.cool(before.cooledSubjects, subject.key, System.currentTimeMillis()))
                    scheduleDebouncedSave()
                }
                BrainRevision(before, currentUserBrain)
            }
        return RepetitiveMark(revision, subject?.label)
    }

    suspend fun cooledSubjects(): CooledSubjects = cooledSubjects(getBrainSnapshot())

    private fun cooledSubjects(
        brain: UserBrain,
        now: Long = System.currentTimeMillis(),
    ): CooledSubjects {
        val active = NeuroCooldown.active(brain.cooledSubjects, now)
        if (active.isEmpty()) return CooledSubjects.NONE
        return CooledSubjects(active, cardSubjects::keysIn)
    }

    /** Takes back what [revision] taught the engine, keeping everything it learned since. */
    suspend fun revert(revision: BrainRevision) {
        withBrainLock {
            currentUserBrain = undo(revision, currentUserBrain)
            storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
        }
        revision.turnedDown?.let { videoId ->
            contentStore.removeTurnedDown(videoId)
            contentStore.persistIfDirty()
        }
    }

    private fun adjustVectorByRejection(
        current: ContentVector,
        target: ContentVector,
        aggressionFactor: Double,
    ): ContentVector {
        val newTopics = current.topics.toMutableMap()
        target.topics.forEach { (key, _) ->
            val currentVal = newTopics[key] ?: 0.0
            if (currentVal > 0) {
                newTopics[key] =
                    (currentVal * aggressionFactor)
                        .coerceAtMost(0.3)
            }
        }
        newTopics.entries.removeAll { (key, weight) -> key in target.topics && weight < NeuroVectorMath.TOPIC_PRUNE_THRESHOLD }
        return current.copy(topics = newTopics)
    }

    // =================================================
    // DISCOVERY QUERY GENERATION
    // =================================================

    suspend fun generateDiscoveryQueries(resetDepth: Boolean = false): List<String> =
        withContext(Dispatchers.Default) {
            val deepFlow = isLearningPaused()
            val followsLive = isFollowingLive()
            if (followsLive) readAhead { liveTitles.readTableAhead() }
            withBrainLock {
                syncBookkeeping(deepFlow)
                val brain = currentUserBrain
                val blocked = brain.blockedTopics

                // Tree depth: a refresh starts broad (depth 0); each load-more
                // regeneration digs one level deeper into every cluster's branches.
                if (resetDepth) discoveryRound = 0
                val depth = discoveryRound
                discoveryRound++

                val titleSearching = isTitleSearching()
                followSubjects()
                val lexicon = subjects.takeIf { titleSearching && !it.isEmpty }
                val ownSeries = if (titleSearching) oneChannelPhrases(takeIdfSnapshot()) else emptySet()
                // A word only ever watched inside such a phrase would go out as the phrase.
                val ownWords = if (ownSeries.isEmpty()) emptySet() else boundWords().filterValues { it in ownSeries }.keys
                val unsearched = if (titleSearching) oneVideoPhrases(brain, takeIdfSnapshot()) + ownSeries + ownWords else emptySet()
                val channels = if (titleSearching) channelInterests().without(pickKeys(brain)) else NeuroChannelInterests.Channels.NONE
                val searches =
                    if (titleSearching) {
                        searchContexts(
                            brain,
                        ).without(ownSeries + brain.forgottenTopics.keys)
                    } else {
                        NeuroSearchContexts.Searches.NONE
                    }
                // A pick never watched lifts the videos that match it; among the searches it is one anchor a refresh and no group of its own.
                val unwatchedPicks = if (titleSearching && NeuroQueryEvidence.isMature(brain)) unwatchedPickKeys(brain) else emptySet()
                // What the viewer removed is searched again only once it was watched again; the watched rows still hold it as a subject.
                val removed = if (titleSearching) brain.forgottenTopics.keys else emptySet()
                val unsaid = unsearched + unwatchedPicks + removed
                val discoveryQueries =
                    discovery.generateQueries(
                        withChannelsAsMade(if (unsaid.isEmpty()) brain else withoutTopics(brain, unsaid), channels),
                        depth = depth,
                        channelEdges = coWatchEdges(brain),
                        contextGroups = contextGroupsOf(brain),
                        searches = searches,
                        channels = channels.names.keys,
                        unwatchedPicks = unwatchedPicks,
                        explore = !isNarrow(),
                        phrases =
                            if (titleSearching) {
                                titleSearches.cursor(
                                    depth == 0,
                                    brain.recentQueryTokens,
                                    NeuroSubjectSearches.texts(
                                        lexicon,
                                        brain.displayForms,
                                        searches,
                                        channels.names.keys,
                                        ownSeries + removed,
                                    ),
                                )
                            } else {
                                null
                            },
                        subjects = lexicon,
                    ) { b -> getPersona(b) }

                var candidates =
                    if (discoveryQueries.isNotEmpty()) {
                        discoveryQueries
                            .map { it.query }
                            .filterNot(NeuroBlockedSearches(blocked, tokenizer)::hides)
                    } else {
                        val preferred = brain.preferredTopics.toList()
                        if (preferred.isNotEmpty()) {
                            preferred.shuffled().take(5)
                        } else {
                            NeuroDiscovery.STARTER_QUERIES
                        }
                    }

                // ── Query rotation: filter queries too similar to recently used ones ──
                if (brain.recentQueryTokens.isNotEmpty() && candidates.size > 3) {
                    candidates = NeuroScoring.rotateQueries(candidates, brain.recentQueryTokens) { tokenizer.tokenize(it).toSet() }
                }

                // ── Skip queries whose recent RESULTS were mostly already shown ──
                val staleExpiryCutoff =
                    System.currentTimeMillis() -
                        NeuroScoring.STALE_QUERY_EXPIRY_HOURS * 60 * 60 * 1000L
                val activeStaleKeys =
                    brain.staleQueries
                        .filter { (_, ts) -> ts > staleExpiryCutoff }
                        .keys
                if (activeStaleKeys.isNotEmpty()) {
                    val fresh =
                        candidates.filter { query ->
                            queryStaleKey(query)?.let { it !in activeStaleKeys } ?: true
                        }
                    if (fresh.size >= 3) {
                        candidates = fresh
                    }
                }

                val cooled = cooledSubjects(brain)
                if (!cooled.isEmpty) {
                    val awake = candidates.filterNot(cooled::isResting)
                    if (awake.size >= 3) candidates = awake
                }

                // ── Track used queries for future rotation; fallback searches were never learned ──
                val updatedRecentTokens =
                    if (discoveryQueries.isEmpty()) {
                        brain.recentQueryTokens
                    } else {
                        (brain.recentQueryTokens + candidates.map { tokenizer.tokenize(it).toSet() })
                            .takeLast(NeuroScoring.RECENT_QUERY_TOKENS_MAX)
                    }

                // ── Advance cluster rotation for the interest clusters actually served ──
                val candidateSet = candidates.toHashSet()
                val servedClusters =
                    discoveryQueries
                        .asSequence()
                        .filter { it.query in candidateSet }
                        .mapNotNull { it.clusterKey }
                        .toSet()
                val rotationNow = System.currentTimeMillis()
                val updatedRotation =
                    if (servedClusters.isEmpty()) {
                        brain.clusterRotation
                    } else {
                        val merged = brain.clusterRotation + servedClusters.associateWith { rotationNow }
                        if (merged.size > NeuroScoring.CLUSTER_ROTATION_MAX) {
                            merged.entries
                                .sortedByDescending { it.value }
                                .take(NeuroScoring.CLUSTER_ROTATION_MAX)
                                .associate { it.key to it.value }
                        } else {
                            merged
                        }
                    }

                currentUserBrain =
                    currentUserBrain.copy(
                        recentQueryTokens = updatedRecentTokens,
                        clusterRotation = updatedRotation,
                    )
                scheduleDebouncedSave(bookkeeping = true)

                if (followsLive) candidates = liveTitles.liveFirst(candidates)

                Log.d(TAG, "Discovery queries (${candidates.size}): ${candidates.take(6)}")

                candidates
            }
        }

    /**
     * With [longTermCandidates], the last of [maxSeeds] goes to a lasting interest none of the
     * recent seeds covers, so a week of one new hobby cannot push the older ones out of the lane.
     */
    suspend fun selectRelatedSeeds(
        candidates: List<GraphSeedInput>,
        maxSeeds: Int = 4,
        longTermCandidates: List<GraphSeedInput> = emptyList(),
    ): List<String> =
        withContext(Dispatchers.Default) {
            if (candidates.isEmpty()) return@withContext emptyList()
            pickRelatedSeeds(withBrainLock { currentUserBrain }, candidates, maxSeeds, longTermCandidates)
        }

    /**
     * The brain a related-seed pick starts from. Read before [generateDiscoveryQueries], which holds the
     * brain for as long as it runs, it lets [selectRelatedSeedsFrom] pick beside it, not after it.
     */
    suspend fun seedPickBrain(): UserBrain {
        val deepFlow = isLearningPaused()
        return withBrainLock {
            syncBookkeeping(deepFlow)
            followSubjects()
            currentUserBrain
        }
    }

    /** [selectRelatedSeeds] from a [brain] read with [seedPickBrain]. */
    suspend fun selectRelatedSeedsFrom(
        brain: UserBrain,
        candidates: List<GraphSeedInput>,
        maxSeeds: Int,
        longTermCandidates: List<GraphSeedInput>,
    ): List<String> =
        withContext(Dispatchers.Default) {
            if (candidates.isEmpty()) return@withContext emptyList()
            pickRelatedSeeds(brain, candidates, maxSeeds, longTermCandidates)
        }

    private suspend fun pickRelatedSeeds(
        brainSnapshot: UserBrain,
        candidates: List<GraphSeedInput>,
        maxSeeds: Int,
        longTermCandidates: List<GraphSeedInput>,
    ): List<String> {
        val now = System.currentTimeMillis()
        val seedCooldownCutoff = now - (NeuroScoring.RELATED_SEED_COOLDOWN_HOURS * 60 * 60 * 1000L)
        val channelSuppressionCutoff = now - (CHANNEL_SUPPRESSION_DAYS * 24 * 60 * 60 * 1000L)
        val excludedChannelIds =
            brainSnapshot.blockedChannels +
                brainSnapshot.suppressedChannels
                    .filter { (_, ts) -> ts > channelSuppressionCutoff }
                    .keys
        val recentSeedIds =
            brainSnapshot.recentRelatedSeeds
                .filter { (_, ts) -> ts > seedCooldownCutoff }
                .keys
        val topicScores = brainSnapshot.interests.topics
        val yields = contentStore.seedYields(now)
        val spent = NeuroSeedYield.spent(yields, now)
        val cooled = cooledSubjects(brainSnapshot, now)
        val restingSeedIds =
            if (cooled.isEmpty) {
                emptySet()
            } else {
                (candidates + longTermCandidates)
                    .filter {
                        cooled.isResting(
                            it.title,
                        )
                    }.mapTo(HashSet()) { it.id }
            }

        // Map seed topic keys to interest communities so the spread-first pick
        // allocates one related seed per MAJOR interest (mma, android, anime…)
        // before any interest gets a second one.
        val clusters = clustersOf(brainSnapshot)
        val topicToCommunity = clusters.flatMap { cluster -> cluster.topics.map { it to cluster.representative } }.toMap()
        val communityOf = { key: String -> topicToCommunity[NeuroScoring.stripDomainTag(key)] ?: key }
        val groupOf = if (contentStore.watchedReadAt != 0L) seedGroups(topicToCommunity, topicScores) else null
        val filed =
            if (yields.isEmpty()) {
                emptyMap()
            } else {
                (candidates + longTermCandidates)
                    .filter { it.id in yields }
                    .associate { it.id to GraphSeedSelector.filedUnder(it, topicScores, communityOf, groupOf) }
            }
        val restingGroups = NeuroSeedYield.restingGroups(filed, yields, now)
        val backed = if (groupOf == null) emptySet() else NeuroSeedYield.backed(spent, filed, yields)
        val hidden = brainSnapshot.suppressedVideoIds.keys + (spent - backed)

        // Seed rotation: newest-first selection kept picking the same seeds every
        // refresh, making the RELATED lane byte-identical. Recently used seeds are
        // cooled down unless that would starve the selection.
        val selected =
            GraphSeedSelector.selectWithLongTerm(
                candidates = candidates.filterNot { it.id in hidden },
                maxSeeds = maxSeeds,
                longTermCandidates = longTermCandidates.filterNot { it.id in hidden },
                communityMass = clusters.associate { it.representative to it.mass },
                communityOf = communityOf,
                now = now,
                cooledIds = recentSeedIds + restingSeedIds,
                excludedChannelIds = excludedChannelIds,
                topicScores = topicScores,
                groupOf = groupOf,
                restingCommunities = restingGroups,
                lastInGroup = backed,
            )
        if (selected.isNotEmpty()) {
            val deepFlow = isLearningPaused()
            withBrainLock {
                syncBookkeeping(deepFlow)
                val updated = currentUserBrain.recentRelatedSeeds.toMutableMap()
                updated.entries.removeAll { it.value < seedCooldownCutoff }
                selected.forEach { updated[it] = now }
                val capped =
                    if (updated.size > NeuroScoring.RECENT_RELATED_SEEDS_MAX) {
                        updated.entries
                            .sortedByDescending { it.value }
                            .take(NeuroScoring.RECENT_RELATED_SEEDS_MAX)
                            .associate { it.key to it.value }
                    } else {
                        updated
                    }
                currentUserBrain = currentUserBrain.copy(recentRelatedSeeds = capped)
                scheduleDebouncedSave(bookkeeping = true)
            }
        }
        return selected
    }

    /** Files a seed by what was kept of its watched title, or by its title read the same way ([NeuroSeedGroups]). */
    internal fun seedGroups(
        groupOfKey: Map<String, String>,
        topicScores: Map<String, Double>,
    ): (GraphSeedInput) -> String {
        val weights = HashMap<String, Double>(topicScores.size)
        topicScores.forEach { (key, weight) -> weights.merge(NeuroScoring.stripDomainTag(key), weight, ::maxOf) }
        val stored = contentStore.watchedById()
        val filed = HashMap<String, String>()
        return { seed ->
            filed.getOrPut(seed.id) {
                val watch = stored[seed.id]
                NeuroSeedGroups.groupOf(
                    watch?.keys ?: subjectReader.keysOf(seed.title),
                    watch?.words ?: titleWords(seed.title),
                    groupOfKey::get,
                ) { weights[it] ?: 0.0 }
            }
        }
    }

    /** The seeds whose related lists brought Home nothing lately and that rest for it ([NeuroSeedYield]). */
    fun spentSeeds(now: Long = System.currentTimeMillis()): Set<String> = NeuroSeedYield.spent(contentStore.seedYields(now), now)

    /** The spent seeds whose lists held nothing for an interest chip either, which shows uploads of any age. */
    fun seedsSpentAtAnyAge(now: Long = System.currentTimeMillis()): Set<String> =
        NeuroSeedYield.spentAtAnyAge(contentStore.seedYields(now), now)

    /** Takes [seedIds] off the rest their pick put them on: their lists were asked for and never came, so nothing was used. */
    suspend fun releaseRelatedSeeds(seedIds: Collection<String>) {
        if (seedIds.isEmpty()) return
        val deepFlow = isLearningPaused()
        withBrainLock {
            syncBookkeeping(deepFlow)
            val resting = currentUserBrain.recentRelatedSeeds
            val kept = resting - seedIds.toSet()
            if (kept.size == resting.size) return@withBrainLock
            currentUserBrain = currentUserBrain.copy(recentRelatedSeeds = kept)
            scheduleDebouncedSave(bookkeeping = true)
        }
    }

    /**
     * Notes what the related lists Home just opened brought, by seed: of each list, the videos Home could
     * show that are not hidden and meet the related lane's relevance floor. Nothing is noted while the
     * floor is not applied yet. What was shown before is not held against a seed, or one that fills the
     * lane would look empty. A list that came back too short to judge is only counted.
     */
    internal suspend fun noteSeedResults(
        lists: Map<String, SeedList>,
        userSubs: Set<String>,
        now: Long = System.currentTimeMillis(),
    ) {
        if (lists.isEmpty()) return
        val fetched = lists.filterValues { it.fetched > 0 }
        withContext(Dispatchers.Default) {
            if (getBrainSnapshot().totalInteractions < NeuroScoring.COLD_START_THRESHOLD) return@withContext
            val found = fetched.mapValues { (_, list) -> pastRelatedFloor(list.ofAnyAge, userSubs, now) ?: return@withContext }
            withBrainLock {
                contentStore.countShortSeedLists(lists.count { it.value.fetched < NeuroSeedYield.MIN_JUDGED }, now)
                found.forEach { (seedId, passed) ->
                    val list = fetched.getValue(seedId)
                    val forHome = list.showable.mapTo(HashSet()) { it.id }
                    contentStore.putSeedYield(seedId, list.fetched, passed.count { it.id in forHome }, now, passed.size)
                }
            }
            scheduleDebouncedSave(bookkeeping = true)
        }
    }

    /** Vector-level topic blocking: [videoVectors] without the videos whose top topics match a topic the viewer blocked. */
    private fun withoutBlockedTopics(
        videoVectors: List<Pair<Video, ContentVector>>,
        brain: UserBrain,
        userSubs: Set<String>,
    ): List<Pair<Video, ContentVector>> {
        val blockedTopicLemmas = brain.blockedTopics.map { tokenizer.keyOf(it) }.toSet()
        if (blockedTopicLemmas.isEmpty()) return videoVectors
        return videoVectors.filter { (video, vector) ->
            NeuroScoring.isKnownChannel(video.channelId, userSubs, brain.channelScores) || !isOnBlockedTopic(vector, blockedTopicLemmas)
        }
    }

    private fun isOnBlockedTopic(
        vector: ContentVector,
        blockedTopicLemmas: Set<String>,
    ): Boolean {
        val topVideoTopics =
            vector.topics.entries
                .sortedByDescending { it.value }
                .take(3)
                .map { it.key }
        // Token-precise: "art" must block "art", not "startup".
        return topVideoTopics.any { topic ->
            val base = NeuroScoring.stripDomainTag(topic)
            val parts = base.split(' ')
            blockedTopicLemmas.any { blocked ->
                base == blocked || parts.contains(blocked)
            }
        }
    }

    /**
     * Of [videos], the ones on a topic the viewer blocked that are shown all the same, their channel being
     * one the viewer follows or watches a lot. Home shows them, but not in a page's first places.
     */
    suspend fun shownDespiteBlockedTopics(
        videos: List<Video>,
        userSubs: Set<String>,
        now: Long = System.currentTimeMillis(),
    ): Set<String> {
        val brain = getBrainSnapshot()
        if (videos.isEmpty() || brain.blockedTopics.isEmpty()) return emptySet()
        val exclusions = feedExclusions(now).sparing(userSubs)
        val blockedTopicLemmas = brain.blockedTopics.map { tokenizer.keyOf(it) }.toSet()
        val idf = takeIdfSnapshotSafe()
        val picks = pickKeys(brain)
        return videos
            .filter { video ->
                exclusions.showsDespiteTopic(video) ||
                    (
                        NeuroScoring.isKnownChannel(video.channelId, userSubs, brain.channelScores) &&
                            isOnBlockedTopic(
                                inContext(video, getOrExtractFeatures(video, idf, brain.channelTopicProfiles[video.channelId]), picks),
                                blockedTopicLemmas,
                            )
                    )
            }.mapTo(HashSet()) { it.id }
    }

    /** The [videos] that are not hidden and meet the related lane's relevance floor; null while the floor is not applied yet. */
    internal suspend fun pastRelatedFloor(
        videos: List<Video>,
        userSubs: Set<String>,
        now: Long = System.currentTimeMillis(),
    ): List<Video>? {
        val brain = getBrainSnapshot()
        if (brain.totalInteractions < NeuroScoring.COLD_START_THRESHOLD) return null
        val exclusions = feedExclusions(now).sparing(userSubs)
        val idf = takeIdfSnapshotSafe()
        val picks = pickKeys(brain)
        val showable = videos.filterNot(exclusions::hidesFromRecommendations)
        return NeuroScoring
            .keepRelevant(
                withoutBlockedTopics(
                    showable.map { it to inContext(it, getOrExtractFeatures(it, idf, brain.channelTopicProfiles[it.channelId]), picks) },
                    brain,
                    userSubs,
                ),
                NeuroVectorMath.PreparedVector(brain.interests),
                NeuroScoring.LANE_RELEVANCE_FLOOR,
                userSubs,
                brain.channelScores,
                tokenizer::specificity,
                narrow = isNarrow(),
            ).map { it.first }
    }

    /**
     * The reels a related reel chain is opened from, with the same six-hour rotation the video
     * seeds get, so two sessions in a row do not reopen the same chain.
     */
    suspend fun selectShortsSeeds(
        candidates: List<ShortsSeedInput>,
        maxSeeds: Int,
    ): List<String> =
        withContext(Dispatchers.Default) {
            if (candidates.isEmpty() || maxSeeds <= 0) return@withContext emptyList()
            val now = System.currentTimeMillis()
            val seedCooldownCutoff = now - (NeuroScoring.RELATED_SEED_COOLDOWN_HOURS * 60 * 60 * 1000L)
            val excludedChannelIds: Set<String>
            val recentSeedIds: Set<String>
            withBrainLock {
                val channelSuppressionCutoff = now - (CHANNEL_SUPPRESSION_DAYS * 24 * 60 * 60 * 1000L)
                excludedChannelIds =
                    currentUserBrain.blockedChannels +
                    currentUserBrain.suppressedChannels.filter { (_, ts) -> ts > channelSuppressionCutoff }.keys
                recentSeedIds = currentUserBrain.recentShortsSeeds.filter { (_, ts) -> ts > seedCooldownCutoff }.keys
            }
            val selected = ShortsSeedSelector.select(candidates, maxSeeds, now, excludedChannelIds, recentSeedIds)
            if (selected.isNotEmpty()) {
                val deepFlow = isLearningPaused()
                withBrainLock {
                    syncBookkeeping(deepFlow)
                    val updated = currentUserBrain.recentShortsSeeds.toMutableMap()
                    updated.entries.removeAll { it.value < seedCooldownCutoff }
                    selected.forEach { updated[it] = now }
                    val capped =
                        updated.entries
                            .sortedByDescending { it.value }
                            .take(NeuroScoring.RECENT_RELATED_SEEDS_MAX)
                            .associate { it.key to it.value }
                    currentUserBrain = currentUserBrain.copy(recentShortsSeeds = capped)
                    scheduleDebouncedSave(bookkeeping = true)
                }
            }
            selected
        }

    /** Blocked + actively suppressed channels, for assembly paths that bypass rank(). */
    suspend fun getExcludedChannelIds(): Set<String> =
        withBrainLock {
            val cutoff = System.currentTimeMillis() - (CHANNEL_SUPPRESSION_DAYS * 24 * 60 * 60 * 1000L)
            currentUserBrain.blockedChannels +
                currentUserBrain.suppressedChannels
                    .filter { (_, ts) -> ts > cutoff }
                    .keys
        }

    /** The blocked topics as one text test, for feed paths whose reels never pass through [rank]. */
    suspend fun blockedContentMatcher(): (title: String, channelName: String) -> Boolean {
        val matchers =
            withBrainLock {
                NeuroScoring.buildBlockedMatchers(
                    currentUserBrain.blockedTopics,
                    NeuroTopicCatalog.TOPIC_CATEGORIES,
                    tokenizer::keyOf,
                )
            }
        if (matchers.isEmpty()) return { _, _ -> false }
        return { title, channelName -> NeuroScoring.isBlockedByText(title, channelName, matchers, tokenizer::keyOf) }
    }

    /** The same suppression windows [rank] applies; the topic matchers are built only if a caller asks. */
    suspend fun feedExclusions(now: Long = System.currentTimeMillis()): FeedExclusions {
        val brain = withBrainLock { currentUserBrain }
        val channelCutoff = now - CHANNEL_SUPPRESSION_DAYS * 86_400_000L
        val matchers by lazy {
            NeuroScoring.buildBlockedMatchers(brain.blockedTopics, NeuroTopicCatalog.TOPIC_CATEGORIES, tokenizer::keyOf)
        }
        return FeedExclusions(
            suppressedVideoIds = brain.suppressedVideoIds.keys,
            blockedChannelIds = brain.blockedChannels,
            suppressedChannelIds = brain.suppressedChannels.filterValues { it > channelCutoff }.keys,
            blockedText = { title, channelName ->
                brain.blockedTopics.isNotEmpty() &&
                    NeuroScoring.isBlockedByText(title, channelName, matchers, tokenizer::keyOf)
            },
            ai = aiListMatcher(),
            hideMembersOnly = hidesMembersOnly(),
            takenTo = { channelId -> NeuroScoring.hasTakenTo(channelId, brain.channelScores) },
        )
    }

    /**
     * Learns a channel's creator-declared keyword tags (+ description lead) into
     * its topic profile and the tag-affinity graph. Authored identity — the
     * strongest channel-level signal available; fetched on subscribe.
     */
    suspend fun onChannelTagsLearned(
        channelId: String,
        tags: List<String>,
        description: String?,
    ) {
        if (channelId.isBlank()) return
        val additions = NeuroChannelKnowledge.profileFromChannelTags(tags, description, tokenizer)
        if (additions.isEmpty()) return
        withBrainLock {
            val profiles = currentUserBrain.channelTopicProfiles.toMutableMap()
            profiles[channelId] = NeuroChannelKnowledge.mergeProfile(profiles[channelId].orEmpty(), additions)

            // Creator-authored co-occurrence: declared tags belong together.
            val tagAffinities = currentUserBrain.tagAffinities.toMutableMap()
            val tokens = additions.keys.take(5).toList()
            for (i in tokens.indices) {
                for (j in i + 1 until tokens.size) {
                    val key = NeuroScoring.makeAffinityKey(tokens[i], tokens[j])
                    tagAffinities[key] =
                        ((tagAffinities[key] ?: 0.0) + NeuroScoring.TAG_AFFINITY_INCREMENT)
                            .coerceAtMost(NeuroScoring.AFFINITY_MAX)
                }
            }
            val cappedTagAffinities =
                if (tagAffinities.size > NeuroScoring.TAG_AFFINITY_MAX_ENTRIES) {
                    tagAffinities.entries
                        .sortedByDescending { it.value }
                        .take(NeuroScoring.TAG_AFFINITY_KEEP_TOP)
                        .associate { it.key to it.value }
                } else {
                    tagAffinities
                }

            currentUserBrain =
                currentUserBrain.copy(
                    channelTopicProfiles = capChannelProfiles(profiles),
                    tagAffinities = cappedTagAffinities,
                )
            scheduleDebouncedSave()
        }
    }

    /**
     * Passive channel profiling from upload titles the subs lane already fetched.
     * Low weight, once per channel per session — teaches what each subscribed
     * channel is about without waiting for the user to click anything.
     */
    suspend fun onChannelUploadsObserved(uploads: List<Video>) {
        if (uploads.isEmpty()) return
        val byChannel = uploads.filter { it.channelId.isNotBlank() }.groupBy { it.channelId }
        if (byChannel.isEmpty()) return
        withBrainLock {
            var profiles: MutableMap<String, Map<String, Double>>? = null
            byChannel.forEach { (channelId, videos) ->
                if (!passiveProfiledChannels.add(channelId)) return@forEach
                val additions =
                    NeuroChannelKnowledge.profileFromUploadTitles(
                        videos.take(6).map { it.title },
                        tokenizer,
                    )
                if (additions.isEmpty()) return@forEach
                val target =
                    profiles ?: currentUserBrain.channelTopicProfiles.toMutableMap().also { profiles = it }
                target[channelId] = NeuroChannelKnowledge.mergeProfile(target[channelId].orEmpty(), additions)
            }
            profiles?.let {
                currentUserBrain = currentUserBrain.copy(channelTopicProfiles = capChannelProfiles(it))
                scheduleDebouncedSave(bookkeeping = true)
            }
        }
    }

    // Evicts the lowest-quality channels' profiles when over the cap. Call under brainMutex.
    private fun capChannelProfiles(profiles: MutableMap<String, Map<String, Double>>): Map<String, Map<String, Double>> {
        if (profiles.size <= NeuroScoring.CHANNEL_PROFILE_MAX_CHANNELS) return profiles
        val channelScores = currentUserBrain.channelScores
        profiles.entries
            .sortedBy { (id, _) -> channelScores[id] ?: 0.0 }
            .take(profiles.size - NeuroScoring.CHANNEL_PROFILE_MAX_CHANNELS)
            .map { it.key }
            .forEach { profiles.remove(it) }
        return profiles.toMap()
    }

    /** Feed-history ids shown within the window — for assembly-time exclusion sets. */
    suspend fun getRecentlyShownVideoIds(withinHours: Long = 48L): Set<String> =
        withBrainLock {
            val cutoff = System.currentTimeMillis() - withinHours * 60 * 60 * 1000L
            currentUserBrain.feedHistory.filter { it.value.lastShown > cutoff }.keys
        }

    /**
     * Marks a discovery query stale when its RESULTS were mostly already shown —
     * a stronger repetition signal than query-wording overlap. Stale queries are
     * skipped by generateDiscoveryQueries for STALE_QUERY_EXPIRY_HOURS; a query
     * that comes back with fresh results clears its mark.
     */
    suspend fun reportQueryResultNovelty(
        query: String,
        novelRatio: Double,
    ) = setQueryStale(query, novelRatio < NeuroScoring.STALE_QUERY_NOVELTY_THRESHOLD)

    /** Rests [query] for the stale window, or lifts the rest: a card it brought was turned down, or that was undone (#2735). */
    suspend fun setQueryStale(
        query: String,
        stale: Boolean,
    ) {
        val key = queryStaleKey(query) ?: return
        val deepFlow = isLearningPaused()
        withBrainLock {
            syncBookkeeping(deepFlow)
            val now = System.currentTimeMillis()
            val expiryCutoff = now - NeuroScoring.STALE_QUERY_EXPIRY_HOURS * 60 * 60 * 1000L
            val updated = currentUserBrain.staleQueries.toMutableMap()
            updated.entries.removeAll { it.value < expiryCutoff }
            if (stale) {
                updated[key] = now
                if (updated.size > NeuroScoring.STALE_QUERY_MAX) {
                    val oldest = updated.entries.minByOrNull { it.value }
                    oldest?.let { updated.remove(it.key) }
                }
            } else {
                updated.remove(key)
            }
            currentUserBrain = currentUserBrain.copy(staleQueries = updated)
            scheduleDebouncedSave(bookkeeping = true)
        }
    }

    private fun queryStaleKey(query: String): String? {
        val tokens = tokenizer.tokenize(query)
        if (tokens.isEmpty()) return null
        return tokens.sorted().joinToString("|")
    }

    // =================================================
    // MAIN RANKING FUNCTION
    // =================================================

    /**
     * [minRelevance] above 0 drops candidates that share less topic overlap with the viewer (see [NeuroScoring.keepRelevant]).
     * [trace] collects why each returned video was admitted.
     */
    suspend fun rank(
        candidates: List<Video>,
        userSubs: Set<String>,
        minRelevance: Double = 0.0,
        trace: RankTrace? = null,
    ): List<Video> = traced(TRACE_RANK) { rankTraced(candidates, userSubs, minRelevance, trace) }

    /** How far Home may move fading and passed subjects down, as the viewer's own opens allow. */
    internal fun allowLive(strength: LiveStrength) {
        liveTitles.strength = strength
    }

    /** The live-interest tier of each of [videos] whose title can be read, for counting what the viewer opens. */
    internal suspend fun liveTiers(videos: List<Video>): Map<String, LiveTier> =
        if (videos.isEmpty() || !isFollowingLive()) {
            emptyMap()
        } else {
            withContext(Dispatchers.Default) { liveTitles.tiersOf(videos) }
        }

    /**
     * [videos] apart: the ones on a subject the viewer is on now, and the ones on a subject they moved
     * on from ([NeuroLiveInterests]). Everything is live while following live interests is off.
     */
    internal suspend fun splitLive(videos: List<Video>): LiveSplit<Video> =
        if (videos.isEmpty() || !isFollowingLive()) {
            LiveSplit.allLive(videos)
        } else {
            withContext(Dispatchers.Default) { liveTitles.split(videos) }
        }

    private suspend fun rankTraced(
        candidates: List<Video>,
        userSubs: Set<String>,
        minRelevance: Double,
        trace: RankTrace?,
    ): List<Video> =
        withContext(Dispatchers.Default) {
            if (candidates.isEmpty()) return@withContext emptyList()

            // Session staleness auto-reset
            val sessionAgeMinutes = getSessionDurationMinutes()
            if (sessionAgeMinutes > NeuroScoring.SESSION_RESET_IDLE_MINUTES ||
                (
                    sessionAgeMinutes > NeuroScoring.SESSION_RESET_EMPTY_MINUTES &&
                        sessionVideoCount == 0
                )
            ) {
                withBrainLock { resetSessionInternal() }
            }

            // Take consistent snapshots under the lock
            val brain: UserBrain
            val idfSnapshot: IdfSnapshot
            val sessionTopics: List<String>
            val impressionSnapshot: Map<String, ImpressionEntry>
            val watchHistorySnapshot: Map<String, WatchEntry>
            val recentInteractionsSnapshot: List<MomentumEntry>

            withBrainLock {
                brain = currentUserBrain
                idfSnapshot = takeIdfSnapshot()
                sessionTopics = sessionTopicHistory.toList()
                impressionSnapshot = impressionCache.toMap()
                watchHistorySnapshot = watchHistory.toMap()
                recentInteractionsSnapshot = recentInteractions.toList()
            }

            val random = rankRandom ?: java.util.Random()
            val now = System.currentTimeMillis()

            // Hard suppression: videos for good, channels for a rolling window
            val channelSuppressionCutoff = now - (CHANNEL_SUPPRESSION_DAYS * 24 * 60 * 60 * 1000L)
            val activeSuppressedVideos = brain.suppressedVideoIds.keys
            val activeSuppressedChannels =
                brain.suppressedChannels
                    .filter { (_, ts) -> ts > channelSuppressionCutoff }
                    .keys

            // Precompute blocked matchers ONCE (precision blocking — see NeuroScoring).
            val blockedMatchers =
                NeuroScoring.buildBlockedMatchers(
                    brain.blockedTopics,
                    NeuroTopicCatalog.TOPIC_CATEGORIES,
                    tokenizer::keyOf,
                )

            // ── Feed overlap ratio (for adaptive jitter + feed history penalty) ──
            val feedOverlapRatio =
                if (candidates.isEmpty() || brain.feedHistory.isEmpty()) {
                    0.0
                } else {
                    val candidateIds = candidates.map { it.id }.toSet()
                    val recentHistoryIds =
                        brain.feedHistory
                            .filter { (_, entry) ->
                                (now - entry.lastShown) < 48L * 60 * 60 * 1000
                            }.keys
                    val overlap = candidateIds.intersect(recentHistoryIds).size
                    (overlap.toDouble() / candidateIds.size).coerceIn(0.0, 1.0)
                }

            // Pre-filter blocked content
            val aiList = aiListMatcher()
            val hideMembersOnly = hidesMembersOnly()
            val filtered =
                candidates.filter { video ->
                    if (video.id in activeSuppressedVideos) return@filter false
                    if (hideMembersOnly && video.isMembersOnly) return@filter false
                    if (video.channelId in activeSuppressedChannels) return@filter false
                    if (video.featuresAnyChannel(brain.blockedChannels)) return@filter false
                    if (aiList.blocks(video)) return@filter false
                    NeuroScoring.isKnownChannel(video.channelId, userSubs, brain.channelScores) ||
                        !NeuroScoring.isBlockedByText(
                            video.title,
                            video.channelName,
                            blockedMatchers,
                            tokenizer::keyOf,
                        )
                }

            if (filtered.isEmpty()) return@withContext emptyList()

            // Hard seen-gate: recently over-shown items are removed, not just
            // penalized — score penalties let high-scoring repeats punch back in.
            val gated = NeuroScoring.applySeenGate(filtered, brain.feedHistory, now) { it.id }

            // Extract all features with consistent IDF snapshot
            val picks = pickKeys(brain)
            val videoVectors =
                gated.map { video ->
                    val channelProfile = brain.channelTopicProfiles[video.channelId]
                    video to inContext(video, getOrExtractFeatures(video, idfSnapshot, channelProfile), picks)
                }

            val unblocked = withoutBlockedTopics(videoVectors, brain, userSubs)

            // The viewer's choice narrows Home's lanes only; Shorts, chips and channel memory rank as before.
            val narrow = minRelevance > 0.0 && isNarrow()
            val vectorFiltered =
                if (minRelevance <= 0.0 || brain.totalInteractions < NeuroScoring.COLD_START_THRESHOLD) {
                    unblocked
                } else {
                    NeuroScoring.keepRelevant(
                        unblocked,
                        NeuroVectorMath.PreparedVector(brain.interests),
                        minRelevance,
                        userSubs,
                        brain.channelScores,
                        tokenizer::specificity,
                        narrow,
                    )
                }

            // How many candidates carry a category decides whether a category probe is worth adding (D4, #907).
            val categorized =
                vectorFiltered.count { (video, _) ->
                    video.category != null ||
                        categoryStore.categoryOf(video.channelId) != null
                }
            Log.d(TAG, "Category known for $categorized of ${vectorFiltered.size} candidates")

            // Time context
            val bucket = TimeBucket.current()
            val timeContextVector = brain.timeVectors[bucket] ?: ContentVector()

            // Skipping several videos in a row earns an exploration slot (see applySmartDiversity); it
            // never reweights scoring, where it once made less relevant videos outscore relevant ones (#907).
            val tasteWeight = 0.8
            val wContext = tasteWeight * 0.5 * NeuroScoring.timeBucketConfidence(brain, bucket)
            val wPersonality = tasteWeight - wContext
            val wNovelty = 0.2

            // Onboarding warmup factor
            val isColdStart = brain.totalInteractions < NeuroScoring.COLD_START_THRESHOLD
            val isOnboarding = brain.totalInteractions < NeuroScoring.ONBOARDING_WARMUP_INTERACTIONS
            val onboardingWarmup =
                if (isOnboarding) {
                    1.0 - (
                        brain.totalInteractions /
                            NeuroScoring.ONBOARDING_WARMUP_INTERACTIONS.toDouble()
                    ) * 0.5
                } else {
                    0.5
                }

            // Precompute lemmatized preferred topics once (was per-candidate)
            val lemmatizedPreferred = brain.preferredTopics.flatMapTo(HashSet(), tokenizer::keysOf)

            // Persona sets exploration appetite: explorers roam, specialists stay focused.
            val personaExploreWeight =
                when (getPersona(brain)) {
                    FlowPersona.EXPLORER -> 1.0
                    FlowPersona.SPECIALIST -> 0.3
                    FlowPersona.INITIATE -> 0.0
                    else -> 0.6
                }
            val exploreWeight = if (narrow) 0.0 else personaExploreWeight

            val scoringParams =
                ScoringParams(
                    brain = brain,
                    userSubs = userSubs,
                    timeContextVector = timeContextVector,
                    wPersonality = wPersonality,
                    wContext = wContext,
                    wNovelty = wNovelty,
                    isColdStart = isColdStart,
                    isOnboarding = isOnboarding,
                    onboardingWarmup = onboardingWarmup,
                    lemmatizedPreferred = lemmatizedPreferred,
                    sessionTopics = sessionTopics,
                    sessionVideoCount = sessionVideoCount,
                    impressions = impressionSnapshot,
                    watchHistory = watchHistorySnapshot,
                    recentInteractions = recentInteractionsSnapshot,
                    candidatePoolSize = gated.size,
                    now = now,
                    exploreWeight = exploreWeight,
                    categoryOf = categoryStore::categoryOf,
                    coWatchPrior = NeuroCoWatchStore.neighbours(coWatchEdges(brain, now)) { isWatchedChannel(brain, it) },
                    lengthBand = lengths.band,
                )

            // Jitter magnitude is invariant across candidates in a single rank() call
            val jitterMagnitude =
                NeuroScoring.calculateAdaptiveJitter(
                    brain.totalInteractions,
                    feedOverlapRatio,
                )

            // Score first, then jitter RELATIVE to the live score distribution.
            // Absolute jitter (0.12-0.20) frequently exceeded typical post-penalty
            // scores, degrading ranking to a shuffle exactly when the feed was stale.
            val baseScored =
                vectorFiltered.map { (video, videoVector) ->
                    Triple(video, videoVector, NeuroScoring.scoreCandidate(video, videoVector, scoringParams))
                }
            val medianScore =
                baseScored
                    .map { it.third }
                    .sorted()
                    .let { sortedScores ->
                        if (sortedScores.isEmpty()) 0.0 else sortedScores[sortedScores.size / 2]
                    }.coerceAtLeast(0.05)
            val jitterUnit = jitterMagnitude * medianScore
            val scored =
                baseScored
                    .map { (video, videoVector, base) ->
                        ScoredVideo(video, base + random.nextDouble() * jitterUnit, videoVector)
                    }.toMutableList()

            // Apply diversity reranking
            val extraExploration = if (!narrow && brain.consecutiveSkips >= NeuroScoring.BOREDOM_SKIPS) 1 else 0
            val viewer = NeuroVectorMath.PreparedVector(brain.interests)
            // Every diversity phase asks, so each candidate is judged once.
            val unrelated = HashMap<String, Boolean>()
            val isUnrelated = { candidate: ScoredVideo ->
                unrelated.getOrPut(candidate.video.id) {
                    brain.totalInteractions >= NeuroScoring.COLD_START_THRESHOLD &&
                        candidate.video.channelId !in userSubs &&
                        (brain.channelScores[candidate.video.channelId] ?: 0.0) < NeuroScoring.KNOWN_CHANNEL_SCORE &&
                        NeuroVectorMath.topicSimilarity(viewer, candidate.vector, tokenizer::specificity) <
                        NeuroScoring.UNRELATED_SIMILARITY
                }
            }
            // A Home lane under the relevance floor never fills with them; the Shorts feed, chips and channel
            // memory still place them last, as they always did.
            return@withContext NeuroScoring.applySmartDiversity(
                scored,
                tokenizer,
                extraExploration,
                isUnrelated,
                trace,
                dropUnrelated = minRelevance > 0.0,
            )
        }

    suspend fun recordFeedImpressions(ids: List<String>) {
        if (ids.isEmpty()) return
        withContext(Dispatchers.Default) { recordFeedImpressionsLocked(ids) }
    }

    private suspend fun recordFeedImpressionsLocked(ids: List<String>) {
        val now = System.currentTimeMillis()
        val deepFlow = isLearningPaused()

        withBrainLock {
            syncBookkeeping(deepFlow)
            val fresh = FeedImpressionLedger.countable(ids, currentUserBrain.feedHistory, now)
            if (fresh.isEmpty()) return@withBrainLock

            fresh.forEach { id ->
                val existing = impressionCache[id]
                if (existing != null) {
                    existing.count++
                    existing.lastSeen = now
                } else {
                    impressionCache[id] = ImpressionEntry(1, now)
                }
            }

            val updatedHistory = currentUserBrain.feedHistory.toMutableMap()
            fresh.forEach { id ->
                val prev = updatedHistory[id]
                updatedHistory[id] =
                    FeedEntry(
                        lastShown = now,
                        showCount = (prev?.showCount ?: 0) + 1,
                    )
            }

            val expiryCutoff =
                now - (
                    NeuroScoring.FEED_HISTORY_EXPIRY_DAYS * 24 * 60 * 60 * 1000
                )
            val pruned =
                if (updatedHistory.size > NeuroScoring.FEED_HISTORY_MAX) {
                    updatedHistory.entries
                        .filter { it.value.lastShown > expiryCutoff }
                        .sortedByDescending { it.value.lastShown }
                        .take(NeuroScoring.FEED_HISTORY_MAX)
                        .associate { it.key to it.value }
                } else {
                    updatedHistory.filter { it.value.lastShown > expiryCutoff }
                }

            currentUserBrain = currentUserBrain.copy(feedHistory = pruned)
            scheduleDebouncedSave(bookkeeping = true)
        }
    }

    // =================================================
    // LEARNING FUNCTION
    // =================================================

    /** Whether a watch of [videoId] was already learned from. */
    suspend fun hasLearnedWatch(videoId: String): Boolean = withBrainLock { videoId in currentUserBrain.watchHistoryMap }

    /** Notes that [videoId] was marked as watched after [played] of it really played; false when it was noted before. */
    suspend fun noteMarkedWatched(
        videoId: String,
        played: Float,
        stillPlaying: Boolean,
    ): Boolean = updateGrades { NeuroWatchGrades.afterMark(it, videoId, played, stillPlaying, System.currentTimeMillis()) }

    /** Takes back what [noteMarkedWatched] noted. */
    suspend fun forgetMarkedWatched(videoId: String) {
        updateGrades { it - videoId }
    }

    private suspend fun updateGrades(change: (Map<String, StoredGrade>) -> Map<String, StoredGrade>): Boolean {
        val changed = withBrainLock { contentStore.updateGrades(change) }
        if (changed) contentStore.persistIfDirty()
        return changed
    }

    /** @param viewerChose false for a video the player started by itself, which teaches less when left early. */
    suspend fun onVideoInteraction(
        video: Video,
        interactionType: InteractionType,
        percentWatched: Float = 0f,
        viewerChose: Boolean = true,
    ): BrainRevision? {
        // Deep Flow mode: freeze vector learning while active and not yet expired
        if (isLearningPaused()) return null
        if (NeuroPlaceholders.isDeviceFile(video.id)) return null

        val (idfSnapshot, blockedKeys) = withBrainLock { takeIdfSnapshot() to blockedKeys(currentUserBrain) }
        val titleVector = getOrExtractFeatures(video, idfSnapshot)
        val videoVector = withoutForgotten(blockedKeys.strip(titleVector), interactionType, percentWatched)
        val hasChannel = NeuroPlaceholders.namesChannel(video.channelId)

        val absoluteMinutesWatched =
            if (
                interactionType == InteractionType.WATCHED && video.duration > 0
            ) {
                (video.duration * percentWatched / 60.0).coerceAtLeast(0.0)
            } else {
                0.0
            }

        val skipShare = NeuroEvidence.skipShare(percentWatched, viewerChose)
        val unchosenSkip = interactionType == InteractionType.SKIPPED && !viewerChose
        var learningRate =
            when (interactionType) {
                InteractionType.CLICK -> {
                    0.03
                }

                InteractionType.LIKED -> {
                    0.30
                }

                InteractionType.SAVED -> {
                    0.22
                }

                InteractionType.WATCHED -> {
                    val baseWatchRate = 0.15 * percentWatched
                    val timeBonus = (
                        ln(1.0 + absoluteMinutesWatched) /
                            ln(1.0 + 60.0) * 0.08
                    )
                    baseWatchRate + timeBonus
                }

                InteractionType.SKIPPED -> {
                    -0.15 * skipShare
                }

                InteractionType.DISLIKED -> {
                    -0.40
                }
            }

        if (video.isShort) {
            learningRate *= NeuroScoring.SHORTS_LEARNING_PENALTY
        }
        var strength = learningRate / NeuroVectorMath.DECAY_REFERENCE_RATE

        return withBrainLock {
            val before = currentUserBrain
            // Maturity damping slows duration, pacing and complexity; topic evidence needs no brake (see NeuroVectorMath.Horizon).
            if (learningRate > 0) {
                val maturityDamping =
                    1.0 / (
                        1.0 +
                            ln(1.0 + currentUserBrain.totalInteractions / 50.0)
                    )
                learningRate *= maturityDamping.coerceIn(0.25, 1.0)
            }

            // 0. Watch velocity: adjust click learning rate based on impression timing
            if (interactionType == InteractionType.CLICK) {
                val impression = impressionCache[video.id]
                if (impression != null) {
                    val secondsSinceImpression =
                        (System.currentTimeMillis() - impression.lastSeen) / 1000.0
                    val clickVelocity =
                        when {
                            secondsSinceImpression < 5.0 -> 1.5

                            // instant click
                            secondsSinceImpression < 30.0 -> 1.0

                            // normal
                            secondsSinceImpression < 120.0 -> 0.8

                            // delayed
                            else -> 0.6 // much later
                        }
                    learningRate *= clickVelocity
                    strength *= clickVelocity
                }
            }

            // 1. Update the long-term and recent taste
            val learningVector = if (learningRate > 0) NeuroVectorMath.phraseFirst(videoVector) else videoVector
            val pickKeys = currentUserBrain.preferredTopics.flatMapTo(HashSet(), tokenizer::keysOf)

            fun learnOn(
                vector: ContentVector,
                horizon: NeuroVectorMath.Horizon,
            ) = if (learningRate > 0) {
                NeuroVectorMath.learn(vector, learningVector, strength, horizon, learningRate, pickKeys)
            } else if (interactionType == InteractionType.SKIPPED) {
                NeuroEvidence.unlearn(vector, videoVector, -strength * NeuroEvidence.SKIP_SHARE, horizon)
            } else {
                NeuroVectorMath.adjustVector(vector, videoVector, learningRate, pruneBelow = NeuroVectorMath.EVIDENCE_PRUNE_THRESHOLD)
            }
            var newGlobal = learnOn(currentUserBrain.globalVector, NeuroVectorMath.LONG_TERM)
            val newRecent = learnOn(currentUserBrain.recentVector, NeuroVectorMath.RECENT)

            // 1a. A real watch, like or save counts at least the acquisition floor for its top
            // topics (see NeuroVectorMath.plantTopics).
            val isStrongSignal =
                interactionType == InteractionType.LIKED ||
                    interactionType == InteractionType.SAVED ||
                    (interactionType == InteractionType.WATCHED && percentWatched >= 0.40f)
            if (isStrongSignal && !video.isShort) {
                newGlobal =
                    NeuroVectorMath.plantTopics(
                        newGlobal,
                        videoVector,
                        NeuroScoring.TOPIC_ACQUISITION_FLOOR,
                        NeuroScoring.TOPIC_ACQUISITION_TOP_K,
                        tokenizer.plantFilter(video, idfSnapshot, ownDocuments = if (isDocumentCounted(video.id)) 1 else 0),
                    )
            }
            if (learningRate > 0 && !video.isShort && !isTurnedDown(videoVector)) {
                newGlobal =
                    NeuroEvidence.raiseToEvidence(newGlobal, videoVector, currentUserBrain.topicEvidence, currentUserBrain.blockedTopics)
            }
            newGlobal = NeuroVectorMath.capTopics(newGlobal, NeuroVectorMath.MAX_GLOBAL_TOPICS, pickKeys)

            // A watch session ends in one WATCHED or SKIPPED; either way the channel posted in that category.
            // A history row holds no category; the one its channel posts in stands in while it is replayed.
            val replayed = learningAt != null
            val categoryId =
                NeuroCategories.idOf(video.category) ?: if (replayed) categoryStore.categoryOf(video.channelId)?.id else null
            val sessionEnded = interactionType == InteractionType.WATCHED || interactionType == InteractionType.SKIPPED
            if (categoryId != null && sessionEnded && !replayed && hasChannel) categoryStore.record(video.channelId, categoryId)
            if (isStrongSignal &&
                !video.isShort
            ) {
                pendingRelated.remove(video.id)?.let { if (hasChannel) coWatchStore.record(video.id, video.channelId, it) }
            }

            // 1b. Shorts-specific vector (not dampened by SHORTS_LEARNING_PENALTY)
            val newShortsVector =
                if (video.isShort) {
                    val shortsRate =
                        when (interactionType) {
                            InteractionType.CLICK -> 0.08
                            InteractionType.LIKED -> 0.20
                            InteractionType.SAVED -> 0.15
                            InteractionType.WATCHED -> 0.10 * percentWatched
                            InteractionType.SKIPPED -> -0.12 * skipShare
                            InteractionType.DISLIKED -> -0.30
                        }
                    NeuroVectorMath.adjustVector(
                        currentUserBrain.shortsVector,
                        videoVector,
                        shortsRate,
                    )
                } else {
                    currentUserBrain.shortsVector
                }

            // 2. Update time bucket
            val bucket = TimeBucket.at(learningNow())
            val currentBucketVec =
                currentUserBrain.timeVectors[bucket]
                    ?: ContentVector()
            val newBucketVec = learnOn(currentBucketVec, NeuroVectorMath.TIME_OF_DAY)
            val newBucketCounts =
                if (learningRate > 0 && !video.isShort) {
                    currentUserBrain.timeBucketCounts + (bucket to (currentUserBrain.timeBucketCounts[bucket] ?: 0) + 1)
                } else {
                    currentUserBrain.timeBucketCounts
                }

            // 3. Channel score
            val currentChScore =
                currentUserBrain.channelScores[video.channelId] ?: 0.5
            val outcome = if (learningRate > 0) 1.0 else 0.0
            val newChScore =
                if (interactionType == InteractionType.DISLIKED) {
                    (currentChScore * NeuroScoring.DISLIKE_CHANNEL_FACTOR).coerceAtLeast(0.01)
                } else if (unchosenSkip) {
                    currentChScore * (1.0 - NeuroScoring.CHANNEL_EMA_ALPHA * skipShare)
                } else {
                    (currentChScore * NeuroScoring.CHANNEL_EMA_DECAY) +
                        (outcome * NeuroScoring.CHANNEL_EMA_ALPHA)
                }
            var newChannelScores =
                if (hasChannel) currentUserBrain.channelScores + (video.channelId to newChScore) else currentUserBrain.channelScores

            // Channel pruning
            if (newChannelScores.size > NeuroScoring.MAX_CHANNEL_SCORES) {
                val sorted = newChannelScores.entries.sortedBy { it.value }
                val keepLow = sorted.take(NeuroScoring.CHANNEL_KEEP_LOW)
                val keepHigh = sorted.takeLast(NeuroScoring.CHANNEL_KEEP_HIGH)
                val keepSet = (keepLow + keepHigh).map { it.key }.toSet()
                newChannelScores =
                    newChannelScores
                        .filter { it.key in keepSet }
            }

            // 4. Consecutive skips. Boredom is passive skipping; an explicit rejection says what the
            // viewer does not want, which is no reason to make the next feed more random (#907).
            val newSkips =
                when (interactionType) {
                    InteractionType.CLICK, InteractionType.LIKED,
                    InteractionType.WATCHED, InteractionType.SAVED,
                    -> {
                        0
                    }

                    // A swiped-away Short is how Shorts are browsed, not a sign of boredom with the feed (#907),
                    // and leaving a video nobody picked is none either.
                    InteractionType.SKIPPED -> {
                        if (video.isShort || unchosenSkip) {
                            currentUserBrain.consecutiveSkips
                        } else {
                            (currentUserBrain.consecutiveSkips + 1).coerceAtMost(NeuroScoring.MAX_CONSECUTIVE_SKIPS)
                        }
                    }

                    InteractionType.DISLIKED -> {
                        currentUserBrain.consecutiveSkips
                    }
                }
            val newRejectionPatterns =
                if (interactionType == InteractionType.DISLIKED) {
                    NeuroScoring.recordRejection(currentUserBrain.rejectionPatterns, videoVector, System.currentTimeMillis())
                } else {
                    currentUserBrain.rejectionPatterns
                }

            // 5. Topic co-occurrence
            var newAffinities = currentUserBrain.topicAffinities
            if (learningRate > 0) {
                val topTopics =
                    videoVector.topics.entries
                        .sortedByDescending { it.value }
                        .take(3)
                        .map { NeuroScoring.stripDomainTag(it.key) }
                        .distinct()
                if (topTopics.size >= 2) {
                    val mutableAffinities = newAffinities.toMutableMap()
                    for (i in topTopics.indices) {
                        for (j in i + 1 until topTopics.size) {
                            val key =
                                NeuroScoring.makeAffinityKey(
                                    topTopics[i],
                                    topTopics[j],
                                )
                            val current = mutableAffinities[key] ?: 0.0
                            mutableAffinities[key] =
                                (current + NeuroScoring.AFFINITY_INCREMENT)
                                    .coerceAtMost(NeuroScoring.AFFINITY_MAX)
                        }
                    }
                    // No per-update value pruning: the old filter (> 0.05) deleted every
                    // newborn edge in the same update that created it (+0.01), so no pair
                    // could EVER accumulate organically. The size cap alone bounds growth —
                    // it evicts the weakest pairs first, which is the pruning we wanted.
                    newAffinities = mutableAffinities
                    if (newAffinities.size > NeuroScoring.AFFINITY_MAX_ENTRIES) {
                        newAffinities =
                            newAffinities.entries
                                .sortedByDescending { it.value }
                                .take(NeuroScoring.AFFINITY_KEEP_TOP)
                                .associate { it.key to it.value }
                    }
                }
            }

            if (interactionType != InteractionType.DISLIKED && !unchosenSkip && !video.isShort && isFollowingLive()) {
                liveTitles.played(video, System.currentTimeMillis())
            }
            if (interactionType == InteractionType.WATCHED && !video.isShort) lengths.played()
            val watchEnded = interactionType == InteractionType.WATCHED || interactionType == InteractionType.SKIPPED
            if (watchEnded && !video.isShort && !replayed) {
                contentStore.updateGrades {
                    NeuroWatchGrades.afterView(
                        it,
                        video.id,
                        percentWatched,
                        viewerChose,
                        learnedBefore = video.id in before.watchHistoryMap,
                        now = System.currentTimeMillis(),
                    )
                }
            }
            if (watchEnded && !video.isShort && contentStore.watchedReadAt != 0L) {
                contentStore.putWatch(
                    video.id,
                    NeuroContentStore.StoredWatch(
                        subjectReader.keysOf(video.title),
                        percentWatched,
                        System.currentTimeMillis(),
                        titleWords(video.title),
                        NeuroTitleRebuild.keptTags(video.tags),
                        channelKey(video.channelName),
                    ),
                )
                followSubjects()
            }

            // 5b. Tag-grounded knowledge: persist the tag-rich vector so this video
            // is scored on real content when it reappears as a bare-title candidate,
            // and record tag co-occurrence edges for interest clustering.
            var newTagAffinities = currentUserBrain.tagAffinities
            if (learningRate > 0 && video.tags.isNotEmpty()) {
                contentStore.put(
                    video.id,
                    videoVector.topics,
                    title = if (isTitleSearching()) titleSearches.stored(video.title) else null,
                )

                val tagTokens =
                    video.tags
                        .asSequence()
                        .flatMap { tokenizer.tokenize(it) }
                        .distinct()
                        .take(NeuroScoring.TAG_AFFINITY_TOKENS)
                        .toList()
                if (tagTokens.size >= 2) {
                    val mutableTags = newTagAffinities.toMutableMap()
                    for (i in tagTokens.indices) {
                        for (j in i + 1 until tagTokens.size) {
                            val key = NeuroScoring.makeAffinityKey(tagTokens[i], tagTokens[j])
                            mutableTags[key] =
                                ((mutableTags[key] ?: 0.0) + NeuroScoring.TAG_AFFINITY_INCREMENT)
                                    .coerceAtMost(NeuroScoring.AFFINITY_MAX)
                        }
                    }
                    newTagAffinities =
                        if (mutableTags.size > NeuroScoring.TAG_AFFINITY_MAX_ENTRIES) {
                            mutableTags.entries
                                .sortedByDescending { it.value }
                                .take(NeuroScoring.TAG_AFFINITY_KEEP_TOP)
                                .associate { it.key to it.value }
                        } else {
                            mutableTags
                        }
                }
            }

            val topicEvidenceSignal =
                calculateTopicEvidenceSignal(
                    interactionType,
                    percentWatched,
                    video.isShort,
                )
            val positiveEvidence =
                updateTopicEvidence(
                    currentUserBrain.topicEvidence,
                    videoVector,
                    video,
                    signalScore = topicEvidenceSignal,
                    isWatchSignal =
                        interactionType == InteractionType.WATCHED &&
                            percentWatched >= 0.40f,
                    isExplicitSignal =
                        interactionType == InteractionType.LIKED ||
                            interactionType == InteractionType.SAVED,
                )
            // Turn-downs are counted whole and can end a subject's searches, so part of a skip counts none.
            val newTopicEvidence =
                if (
                    (interactionType == InteractionType.SKIPPED && !unchosenSkip) ||
                    interactionType == InteractionType.DISLIKED
                ) {
                    bumpNegativeEvidence(positiveEvidence, videoVector)
                } else {
                    positiveEvidence
                }

            // 6. Update IDF counters on interaction
            if (learningRate > 0 && countDocument(video.id) { tokenizer.documentTerms(video, titleVector) }) {
                compactIdfIfNeeded()

                if (idfTotalDocuments % 100 == 0) {
                    featureCache.clear()
                }
            }

            // 7. Persona tracking
            val rawPersona = getPersona(currentUserBrain)
            val lastPersonaName = currentUserBrain.lastPersona
            val newStability =
                if (rawPersona.name == lastPersonaName) {
                    (currentUserBrain.personaStability + 1)
                        .coerceAtMost(NeuroScoring.PERSONA_MAX_STABILITY)
                } else {
                    1
                }

            // 8. Session tracking
            val primaryTopic =
                videoVector.topics
                    .maxByOrNull { it.value }
                    ?.key
            if (primaryTopic != null) {
                sessionTopicHistory.add(primaryTopic)
                while (sessionTopicHistory.size > SESSION_TOPIC_HISTORY_MAX) {
                    sessionTopicHistory.removeAt(0)
                }
            }
            sessionVideoCount++

            // 9. Channel topic profile update
            var newChannelProfiles = currentUserBrain.channelTopicProfiles
            if (learningRate > 0 && hasChannel) {
                val channelId = video.channelId
                val existingProfile =
                    newChannelProfiles[channelId]?.toMutableMap()
                        ?: mutableMapOf()

                videoVector.topics.forEach { (topic, weight) ->
                    val current = existingProfile[topic] ?: 0.0
                    existingProfile[topic] = current +
                        (weight - current) * NeuroScoring.CHANNEL_PROFILE_LEARNING_RATE
                }

                val profileIterator = existingProfile.iterator()
                while (profileIterator.hasNext()) {
                    val entry = profileIterator.next()
                    if (!videoVector.topics.containsKey(entry.key)) {
                        entry.setValue(entry.value * 0.98)
                    }
                    if (entry.value < NeuroScoring.CHANNEL_PROFILE_PRUNE_THRESHOLD) {
                        profileIterator.remove()
                    }
                }

                val pruned =
                    if (existingProfile.size > NeuroScoring.CHANNEL_PROFILE_MAX_TOPICS) {
                        existingProfile.entries
                            .sortedByDescending { it.value }
                            .take(NeuroScoring.CHANNEL_PROFILE_MAX_TOPICS)
                            .associate { it.key to it.value }
                    } else {
                        existingProfile.toMap()
                    }

                val mutableProfiles = newChannelProfiles.toMutableMap()
                mutableProfiles[channelId] = pruned

                if (mutableProfiles.size > NeuroScoring.CHANNEL_PROFILE_MAX_CHANNELS) {
                    val channelScoreMap = currentUserBrain.channelScores
                    val sorted =
                        mutableProfiles.entries.sortedBy { (id, _) ->
                            channelScoreMap[id] ?: 0.0
                        }
                    val toRemove =
                        sorted.take(
                            mutableProfiles.size - NeuroScoring.CHANNEL_PROFILE_MAX_CHANNELS,
                        )
                    toRemove.forEach { mutableProfiles.remove(it.key) }
                }

                newChannelProfiles = mutableProfiles
            }

            // 10. Engagement momentum tracking
            if (primaryTopic != null) {
                recentInteractions.add(MomentumEntry(primaryTopic, learningRate > 0))
                while (recentInteractions.size > NeuroScoring.MOMENTUM_WINDOW) {
                    recentInteractions.removeAt(0)
                }
            }

            if (learningRate > 0) {
                impressionCache.remove(video.id)
            }

            if (interactionType == InteractionType.WATCHED &&
                percentWatched > NeuroScoring.WATCHED_THRESHOLD_SAMPLED
            ) {
                val existing = watchHistory[video.id]
                if (existing == null ||
                    percentWatched > existing.percentWatched
                ) {
                    watchHistory[video.id] =
                        WatchEntry(
                            percentWatched,
                            System.currentTimeMillis(),
                        )
                    while (watchHistory.size > NeuroScoring.WATCH_HISTORY_MAX) {
                        val oldestKey = watchHistory.keys.first()
                        watchHistory.remove(oldestKey)
                    }
                }
            }

            val watchHistoryMap =
                watchHistory.mapValues { (_, entry) ->
                    entry.percentWatched
                }

            val profile = currentUserBrain.languageProfile ?: tokenizer.languageProfile
            val language =
                if (learningRate > 0 && interactionType == InteractionType.WATCHED) {
                    val firstLine =
                        video.description
                            .lineSequence()
                            .firstOrNull { it.isNotBlank() }
                            .orEmpty()
                    NeuroLanguages.vote(profile, currentUserBrain.languageVotes, NeuroLanguages.detectText("${video.title}\n$firstLine"))
                } else {
                    profile to currentUserBrain.languageVotes
                }
            if (language.first != profile) {
                Log.i(TAG, "Language profile $profile → ${language.first}")
                tokenizer.languageProfile = language.first
            }

            currentUserBrain =
                currentUserBrain.copy(
                    globalVector = newGlobal,
                    recentVector = newRecent,
                    timeVectors =
                        currentUserBrain.timeVectors +
                            (bucket to newBucketVec),
                    timeBucketCounts = newBucketCounts,
                    channelScores = newChannelScores,
                    topicAffinities = newAffinities,
                    totalInteractions = currentUserBrain.totalInteractions + 1,
                    consecutiveSkips = newSkips,
                    lastPersona = rawPersona.name,
                    personaStability = newStability,
                    idfWordFrequency = idfWordFrequency.toMap(),
                    idfTotalDocuments = idfTotalDocuments,
                    watchHistoryMap = watchHistoryMap,
                    categoryAffinity =
                        if (categoryId != null && isStrongSignal && !video.isShort) {
                            NeuroCategories.learn(currentUserBrain.categoryAffinity, categoryId)
                        } else {
                            currentUserBrain.categoryAffinity
                        },
                    formatAffinity =
                        if (learningRate > 0 && !video.isShort) {
                            NeuroFormats.learn(currentUserBrain.formatAffinity, videoVector.formats)
                        } else {
                            currentUserBrain.formatAffinity
                        },
                    languageProfile = language.first,
                    languageVotes = language.second,
                    displayForms =
                        if (learningRate > 0) {
                            val keys = learningVector.topics.keys
                            val fromTitle =
                                NeuroDisplayForms.record(
                                    currentUserBrain.displayForms,
                                    NeuroDisplayForms.spellingsIn(video.title, keys, tokenizer),
                                ) { it in newGlobal.topics }
                            // Keys stemmed from tags or the channel name still read as written somewhere.
                            val elsewhere = (video.tags + video.channelName).joinToString(" | ")
                            NeuroDisplayForms.fillGaps(fromTitle, NeuroDisplayForms.spellingsIn(elsewhere, keys, tokenizer)) {
                                it in
                                    newGlobal.topics
                            }
                        } else {
                            currentUserBrain.displayForms
                        },
                    channelTopicProfiles = newChannelProfiles,
                    shortsVector = newShortsVector,
                    topicEvidence = newTopicEvidence,
                    tagAffinities = newTagAffinities,
                    rejectionPatterns = newRejectionPatterns,
                    channelMemory =
                        if (interactionType == InteractionType.DISLIKED) {
                            ChannelMemory.recordRejection(
                                currentUserBrain.channelMemory,
                                video.channelId,
                                video.channelName,
                                System.currentTimeMillis(),
                            )
                        } else {
                            currentUserBrain.channelMemory
                        },
                )

            scheduleDebouncedSave()
            BrainRevision(before, currentUserBrain)
        }
    }

    /** Fire-and-forget interaction on the engine's own scope (survives ViewModel teardown). */
    fun onVideoInteractionAsync(
        video: Video,
        interactionType: InteractionType,
        percentWatched: Float = 0f,
        viewerChose: Boolean = true,
    ) {
        saveScope.launch {
            try {
                onVideoInteraction(video, interactionType, percentWatched, viewerChose)
            } catch (e: Exception) {
                Log.w(TAG, "Async interaction dispatch failed for ${video.id}", e)
            }
        }
    }

    /**
     * Live subscription changes are strong channel-intent signals. Subscribing lifts
     * the channel's quality floor and clears any inferred suppression; unsubscribing
     * caps it back to neutral (it is not a dislike).
     */
    suspend fun onChannelSubscriptionChanged(
        channelId: String,
        channelName: String,
        subscribed: Boolean,
    ) {
        if (channelId.isBlank()) return
        withBrainLock {
            val scores = currentUserBrain.channelScores.toMutableMap()
            val current = scores[channelId] ?: 0.5
            if (subscribed) {
                scores[channelId] = maxOf(current, 0.65)
                val nameTokens = tokenizer.tokenizeChannelName(channelName)
                val newGlobal =
                    if (nameTokens.isNotEmpty()) {
                        NeuroVectorMath.learn(
                            currentUserBrain.globalVector,
                            ContentVector(topics = nameTokens.associateWith { 0.5 }),
                            SUBSCRIPTION_RATE / NeuroVectorMath.DECAY_REFERENCE_RATE,
                            NeuroVectorMath.LONG_TERM,
                            SUBSCRIPTION_RATE,
                            pickKeys(currentUserBrain),
                        )
                    } else {
                        currentUserBrain.globalVector
                    }
                currentUserBrain =
                    currentUserBrain.copy(
                        channelScores = scores,
                        suppressedChannels = currentUserBrain.suppressedChannels - channelId,
                        globalVector = newGlobal,
                    )
            } else {
                scores[channelId] = minOf(current, 0.5)
                currentUserBrain = currentUserBrain.copy(channelScores = scores)
            }
            scheduleDebouncedSave()
        }
    }

    /**
     * A typed search is the most explicit interest statement in the product.
     * Records explicit topic evidence and plants the query's phrase-level topics
     * (see NeuroSearchLearning) without counting as a full interaction.
     */
    suspend fun onSearchQuery(rawQuery: String) {
        if (rawQuery.isBlank() || isLearningPaused()) return
        withBrainLock {
            val learned =
                NeuroSearchLearning.learn(currentUserBrain, rawQuery, tokenizer, System.currentTimeMillis())
                    ?: return
            val spellings = NeuroDisplayForms.spellingsIn(rawQuery, learned.globalVector.topics.keys, tokenizer)
            currentUserBrain =
                learned.copy(
                    topicEvidence = capEvidence(learned.topicEvidence.toMutableMap()),
                    displayForms = NeuroDisplayForms.fillGaps(learned.displayForms, spellings) { it in learned.globalVector.topics },
                    // Searching for a topic the viewer removed is asking for it again.
                    forgottenTopics = learned.forgottenTopics - learned.globalVector.topics.keys,
                )
            scheduleDebouncedSave()
        }
    }

    // =================================================
    // FEATURE EXTRACTION (delegates to NeuroTokenizer)
    // =================================================

    private fun getOrExtractFeatures(
        video: Video,
        idfSnapshot: IdfSnapshot,
        channelProfile: Map<String, Double>? = null,
    ): ContentVector {
        val cacheKey = video.id
        val hasTags = video.tags.isNotEmpty()
        if (!hasTags) {
            synchronized(featureCache) {
                featureCache[cacheKey]?.let { return it }
            }
        }
        var vector = tokenizer.extractFeatures(video, idfSnapshot, channelProfile)
        if (!hasTags) {
            // A bare-title candidate we have watched before: score it on the
            // tag-rich vector stored at watch time instead of its title alone.
            contentStore.topicsFor(video.id)?.let { storedTopics ->
                vector = vector.copy(topics = storedTopics)
            }
            synchronized(featureCache) {
                featureCache[cacheKey] = vector
            }
        }
        return vector
    }

    /** The strongest topics of [video], read without learning anything from it. */
    suspend fun topTopicsFor(
        video: Video,
        limit: Int,
    ): List<String> =
        getOrExtractFeatures(video, takeIdfSnapshotSafe())
            .topics.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }

    private fun takeIdfSnapshot(): IdfSnapshot =
        IdfSnapshot(
            wordFrequency = idfWordFrequency.toMap(),
            totalDocs = idfTotalDocuments,
        )

    private suspend fun takeIdfSnapshotSafe(): IdfSnapshot = withBrainLock { takeIdfSnapshot() }

    // =================================================
    // SEEN SHORTS
    // =================================================

    suspend fun recordSeenShorts(shortIds: List<String>) {
        if (shortIds.isEmpty()) return
        val deepFlow = isLearningPaused()
        withBrainLock {
            syncBookkeeping(deepFlow)
            val now = System.currentTimeMillis()
            val updated = currentUserBrain.seenShortsHistory.toMutableMap()
            // Every sighting refreshes the stamp, so the seven-day window runs from the last time on screen.
            shortIds.forEach { id -> updated[id] = now }
            if (updated.size > NeuroScoring.SEEN_SHORTS_MAX) {
                val toRemove =
                    updated.entries
                        .sortedBy { it.value }
                        .take(updated.size - NeuroScoring.SEEN_SHORTS_MAX)
                toRemove.forEach { updated.remove(it.key) }
            }
            currentUserBrain = currentUserBrain.copy(seenShortsHistory = updated)
            scheduleDebouncedSave(bookkeeping = true)
        }
    }

    suspend fun getRecentlySeenShorts(): Set<String> =
        withBrainLock {
            val now = System.currentTimeMillis()
            val expiryMs = NeuroScoring.SEEN_SHORT_EXPIRY_DAYS * 24L * 60 * 60 * 1000
            currentUserBrain.seenShortsHistory
                .filter { (_, ts) -> (now - ts) < expiryMs }
                .keys
        }

    // =================================================
    // EXPORT / IMPORT (delegates to NeuroStorage)
    // =================================================

    suspend fun exportBrainToStream(output: OutputStream): Boolean {
        val brainCopy = withBrainLock { deepFlowBookkeeping.persistable(currentUserBrain) }
        return storage.exportToStream(brainCopy, output)
    }

    /** [afterSync] marks a brain merged with peers, whose keys may follow an older key spec. */
    suspend fun importBrainFromStream(
        input: InputStream,
        afterSync: Boolean = false,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val finalBrain =
                    storage.importFromStream(input)
                        ?: return@withContext false

                withBrainLock {
                    // Imported brains may pre-date the current maintenance, so run it.
                    val maintained = runMaintenanceIfNeeded(withLanguageProfile(finalBrain))
                    currentUserBrain = if (afterSync) NeuroKeyMigration.afterSync(maintained, tokenizer) else maintained
                    deepFlowBookkeeping.forget()
                    // From the maintained brain: maintenance re-keys words, and the next event saves this map over it.
                    idfWordFrequency = currentUserBrain.idfWordFrequency.toMutableMap()
                    idfTotalDocuments = currentUserBrain.idfTotalDocuments
                    countedDocuments.clear()
                    watchHistory.clear()
                    finalBrain.watchHistoryMap.forEach { (id, pct) ->
                        watchHistory[id] = WatchEntry(pct, System.currentTimeMillis())
                    }
                    storage.save(deepFlowBookkeeping.persistable(currentUserBrain))
                }
                Log.i(
                    TAG,
                    "Brain imported (${finalBrain.totalInteractions} " +
                        "interactions, ${finalBrain.timeVectors.count {
                            it.value.topics.isNotEmpty()
                        }} active time buckets)",
                )
                true
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                false
            }
        }

    // =================================================
    // PERSONA ENGINE
    // =================================================

    fun getPersona(brain: UserBrain): FlowPersona {
        if (brain.totalInteractions < 15) return FlowPersona.INITIATE

        val v = brain.globalVector

        val sortedTopics = v.topics.values.sortedDescending()
        val topScore = sortedTopics.firstOrNull() ?: 0.0
        val diversityIndex =
            if (sortedTopics.size >= 5 && topScore > 0) {
                sortedTopics[4] / topScore
            } else {
                0.0
            }

        val musicKeywords =
            setOf(
                "music",
                "song",
                "lyrics",
                "remix",
                "lofi",
                "playlist",
                "official audio",
            )
        val musicScore =
            v.topics.entries
                .filter {
                    musicKeywords.contains(it.key) ||
                        it.key.contains("feat")
                }.sumOf { it.value }
        val totalScore = v.topics.values.sum()

        fun mag(cv: ContentVector) = cv.topics.values.sum()
        val nightMag = (
            mag(
                brain.timeVectors[TimeBucket.WEEKDAY_NIGHT]
                    ?: ContentVector(),
            ) +
                mag(
                    brain.timeVectors[TimeBucket.WEEKEND_NIGHT]
                        ?: ContentVector(),
                )
        )
        val morningMag = (
            mag(
                brain.timeVectors[TimeBucket.WEEKDAY_MORNING]
                    ?: ContentVector(),
            ) +
                mag(
                    brain.timeVectors[TimeBucket.WEEKEND_MORNING]
                        ?: ContentVector(),
                )
        )
        val isNocturnal = nightMag > (morningMag * 1.5) && nightMag > 5.0

        val rawPersona =
            when {
                totalScore > 0 &&
                    musicScore > (totalScore * 0.4) -> FlowPersona.AUDIOPHILE

                v.isLive > 0.6 -> FlowPersona.LIVEWIRE

                isNocturnal -> FlowPersona.NIGHT_OWL

                brain.totalInteractions > 500 &&
                    v.pacing > 0.65 -> FlowPersona.BINGER

                v.complexity > 0.75 -> FlowPersona.SCHOLAR

                v.duration > 0.70 -> FlowPersona.DEEP_DIVER

                v.duration < 0.35 &&
                    v.pacing > 0.60 -> FlowPersona.SKIMMER

                diversityIndex < 0.25 -> FlowPersona.SPECIALIST

                else -> FlowPersona.EXPLORER
            }

        val lastPersona =
            brain.lastPersona?.let { name ->
                FlowPersona.entries.find { it.name == name }
            }

        return if (lastPersona != null &&
            rawPersona != lastPersona &&
            brain.personaStability < NeuroScoring.PERSONA_STABILITY_THRESHOLD
        ) {
            lastPersona
        } else {
            rawPersona
        }
    }
}
