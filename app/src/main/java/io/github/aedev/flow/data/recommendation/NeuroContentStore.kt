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

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

/**
 * Persistent per-video content index. Tags are only available when a video is
 * OPENED (full StreamInfo) — feed candidates arrive with bare titles. This store
 * keeps the tag-rich topic vector computed at watch time so that when the same
 * video reappears as a candidate it is scored on real content, not its title.
 * Representations accumulate from engagement — the SimClusters tweet-embedding
 * idea, miniaturized.
 */
internal class NeuroContentStore(
    private val appContext: Context,
    /** False for an index worked on in memory only ([NeuroTitleRebuild]): it starts empty and is never written. */
    private val persisted: Boolean = true,
) {
    companion object {
        private const val TAG = "FlowNeuroEngine"
        private const val MAX_ENTRIES = 1500
        private const val MAX_PLAYS = NeuroLiveInterests.MAX_PLAYS

        /** With only [MAX_PLAYS] to compare with, more of the cards held as turned down were wanted ones. */
        private const val MAX_PLAYS_KEPT = 800
        private const val TOPICS_PER_ENTRY = 12

        /** As many rows as the watch history is read back for the live plays. */
        const val MAX_WATCHED = 800
        private const val MAX_TURNED_DOWN = 200
    }

    /**
     * What a related seed's list brought when Home last opened it at [at] ([NeuroSeedYield]): of [judged]
     * results [passed] could be shown and met the relevance floor, [ofAnyAge] with the ones only too old
     * for Home; [best] is the most any list of it brought. [lows] lists in a row brought one result, and
     * the seed was found spent [spells] times in a row, last at [spentAt].
     */
    @Serializable
    data class StoredSeedYield(
        val judged: Int = 0,
        val passed: Int = 0,
        val best: Int = 0,
        val at: Long = 0L,
        val ofAnyAge: Int = 0,
        val lows: Int = 0,
        val spells: Int = 0,
        val spentAt: Long = 0L,
    )

    /**
     * One day of related lists: how many were read whole, what they brought past the floor in all, how
     * many brought next to nothing, and how many came back too [short] to judge. Then the looks that test
     * the memory's own rules, each with how many of them brought a lane something: a [second] look after
     * one low list, a seed [back] from a rest, and one asked [early], while it still rested.
     */
    @Serializable
    data class StoredSeedDay(
        val lists: Int = 0,
        val passed: Int = 0,
        val dead: Int = 0,
        val short: Int = 0,
        val second: Int = 0,
        val secondWorked: Int = 0,
        val back: Int = 0,
        val backWorked: Int = 0,
        val early: Int = 0,
        val earlyWorked: Int = 0,
    )

    /** A noun group of the video's title as [NeuroTitleReader] read it; [words] are lowercase, joined by spaces. */
    @Serializable
    data class StoredPart(
        val role: String = "",
        val words: String = "",
    )

    /** The title's noun groups in title order and the formats it announces, for [NeuroTitlePhrases]. */
    @Serializable
    data class StoredTitle(
        val parts: List<StoredPart> = emptyList(),
        val formats: List<String> = emptyList(),
    )

    @Serializable
    data class StoredVector(
        val topics: Map<String, Double> = emptyMap(),
        val at: Long = 0L,
        /** Kept only while searching by watched titles is switched on in Diagnostics. */
        val title: StoredTitle? = null,
    )

    /** A played video for [NeuroLiveInterests]: the packed vector of its title and when it was played. No title is kept. */
    @Serializable
    data class StoredPlay(
        val v: String = "",
        val at: Long = 0L,
    )

    /**
     * A watched video for [NeuroSubjects]: the subject keys of its title, how much of it played and when.
     * [words] are the title's other keys, so an interest knows which videos it was watched in
     * ([NeuroTopicContexts]); [tags] are the creator's, kept so the interests can be learned again
     * with them, and [by] is the key of the channel's name ([NeuroChannelInterests]). No title is kept.
     */
    @Serializable
    data class StoredWatch(
        val keys: List<String> = emptyList(),
        val share: Float = 0f,
        val at: Long = 0L,
        val words: List<String> = emptyList(),
        val tags: List<String> = emptyList(),
        val by: String = "",
    )

    @Serializable
    data class ContentIndex(
        val vectors: Map<String, StoredVector> = emptyMap(),
        val keySpec: Int = 0,
        /** Kept only while title reading is switched on in Diagnostics. */
        val plays: Map<String, StoredPlay> = emptyMap(),
        /** Kept only while title reading is switched on in Diagnostics. */
        val watched: Map<String, StoredWatch> = emptyMap(),
        /** When [watched] was last read out of the whole watch history; 0 while it never was. */
        val watchedReadAt: Long = 0L,
        /** Kept only while title reading is switched on in Diagnostics. */
        val turnedDown: Map<String, StoredPlay> = emptyMap(),
        /** By seed video id; this file stays on the device, out of backups and sync. */
        val seeds: Map<String, StoredSeedYield> = emptyMap(),
        /** By local date, to tell on the device whether fewer lists come back empty. */
        val seedDays: Map<String, StoredSeedDay> = emptyMap(),
        /** The [NeuroTitleVectors.TABLE_VERSION] that [plays] and [turnedDown] were read with. */
        val titleTable: Int = 0,
        /** The videos whose history row says more than was watched, by id ([NeuroWatchGrades]). */
        val grades: Map<String, StoredGrade> = emptyMap(),
    )

    private object ContentSerializer : Serializer<ContentIndex> {
        override val defaultValue: ContentIndex = ContentIndex()

        override suspend fun readFrom(input: InputStream): ContentIndex =
            try {
                val text = input.bufferedReader().readText()
                if (text.isBlank()) {
                    defaultValue
                } else {
                    Json { ignoreUnknownKeys = true }.decodeFromString<ContentIndex>(text)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to read content index", e)
                defaultValue
            }

        override suspend fun writeTo(
            t: ContentIndex,
            output: OutputStream,
        ) {
            output.write(Json.encodeToString(t).toByteArray())
        }
    }

    private val contentDataStore: DataStore<ContentIndex> by lazy {
        DataStoreFactory.create(
            serializer = ContentSerializer,
            produceFile = { ProfileFiles.dataStore(appContext, StoreScope.PROFILE_PRIVATE, "flow_neuro_content_v1.json") },
        )
    }

    @Volatile
    private var vectors: Map<String, StoredVector> = emptyMap()

    @Volatile
    private var plays: Map<String, StoredPlay> = emptyMap()

    @Volatile
    private var watched: Map<String, StoredWatch> = emptyMap()

    @Volatile
    private var turnedDown: Map<String, StoredPlay> = emptyMap()

    @Volatile
    private var seeds: Map<String, StoredSeedYield> = emptyMap()

    @Volatile
    private var seedDays: Map<String, StoredSeedDay> = emptyMap()

    /** Kept whether title reading is on or not: switching it on is what reads the history. */
    @Volatile
    var grades: Map<String, StoredGrade> = emptyMap()
        private set

    /** When the subjects were last read out of the whole watch history; 0 while they never were. */
    @Volatile
    var watchedReadAt = 0L
        private set

    @Volatile
    private var titleTable = NeuroTitleVectors.TABLE_VERSION

    /** True while kept titles are vectors of an earlier table, which do not compare with those of this one. */
    val titlesOutdated: Boolean get() = titleTable < NeuroTitleVectors.TABLE_VERSION

    @Volatile
    private var dirty = false

    /** Changes whenever the stored videos do, so what was built from them can be kept until then. */
    @Volatile
    var revision = 0
        private set

    suspend fun load() {
        if (!persisted) return
        withContext(Dispatchers.IO) {
            try {
                adopt(contentDataStore.data.first())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load content index", e)
            }
        }
    }

    /** Takes [index] as what was kept. */
    fun adopt(index: ContentIndex) {
        // Vectors keyed by an older key spec hold chance pairs; videos refill it as they are opened (#907).
        if (index.keySpec < NeuroKeySpec.VERSION) {
            vectors = emptyMap()
            dirty = index.vectors.isNotEmpty()
        } else {
            vectors = index.vectors
        }
        plays = index.plays
        watched = index.watched
        watchedReadAt = index.watchedReadAt
        turnedDown = index.turnedDown
        titleTable = if (plays.isEmpty() && turnedDown.isEmpty()) NeuroTitleVectors.TABLE_VERSION else index.titleTable
        seeds = index.seeds
        seedDays = index.seedDays
        grades = index.grades
        revision++
    }

    /** What is kept now, as it is written. */
    fun index(): ContentIndex =
        ContentIndex(vectors, NeuroKeySpec.VERSION, plays, watched, watchedReadAt, turnedDown, seeds, seedDays, titleTable, grades)

    /** Fast, non-suspending read for the ranking hot path. */
    fun topicsFor(videoId: String): Map<String, Double>? = vectors[videoId]?.topics

    fun size(): Int = vectors.size

    /** The titles read so far, in the order the videos are kept. */
    fun titles(): List<StoredTitle> = vectors.values.mapNotNull { it.title }

    /** Records the tag-rich vector of an opened video and its [title] when it was read, LRU-pruned by write time. */
    fun put(
        videoId: String,
        topics: Map<String, Double>,
        now: Long = System.currentTimeMillis(),
        title: StoredTitle? = null,
    ) {
        if (videoId.isBlank() || topics.isEmpty()) return
        val trimmed =
            topics.entries
                .sortedByDescending { it.value }
                .take(TOPICS_PER_ENTRY)
                .associate { it.key to it.value }
        val updated = vectors.toMutableMap()
        updated[videoId] = StoredVector(trimmed, now, title)
        vectors =
            if (updated.size > MAX_ENTRIES) {
                updated.entries
                    .sortedByDescending { it.value.at }
                    .take(MAX_ENTRIES)
                    .associate { it.key to it.value }
            } else {
                updated
            }
        dirty = true
        revision++
    }

    /** The plays live interests are judged by: the newest [MAX_PLAYS]. */
    fun plays(): Collection<StoredPlay> = if (plays.size <= MAX_PLAYS) plays.values else playsKept().take(MAX_PLAYS)

    /** Every play kept, newest first: what the viewer watches, to tell it from what they turned down ([NeuroTurnedDown]). */
    fun playsKept(): List<StoredPlay> = plays.values.sortedByDescending { it.at }

    /** Records that [videoId] was played at [now], keeping the newest [MAX_PLAYS_KEPT]. */
    fun putPlay(
        videoId: String,
        packed: String,
        now: Long = System.currentTimeMillis(),
    ) {
        if (videoId.isBlank() || packed.isEmpty()) return
        val updated = plays.toMutableMap()
        updated[videoId] = StoredPlay(packed, now)
        plays =
            if (updated.size > MAX_PLAYS_KEPT) {
                updated.entries
                    .sortedByDescending { it.value.at }
                    .take(MAX_PLAYS_KEPT)
                    .associate { it.key to it.value }
            } else {
                updated
            }
        dirty = true
        revision++
    }

    /** Adds the [found] plays that are not kept yet: a play noted as it happened is never overwritten. */
    fun addPlays(found: Map<String, StoredPlay>) {
        val missing = found.filterKeys { it.isNotBlank() && it !in plays }
        if (missing.isEmpty()) return
        plays =
            (plays + missing)
                .entries
                .sortedByDescending { it.value.at }
                .take(MAX_PLAYS_KEPT)
                .associate { it.key to it.value }
        dirty = true
        revision++
    }

    /**
     * Puts [read], packed vectors by video id, in place of those kept for the same videos, each at its own
     * time; null forgets the video. What [read] does not name stays as it was and ages out.
     */
    fun replaceTitles(read: Map<String, String?>) {
        plays = plays.withTitles(read)
        turnedDown = turnedDown.withTitles(read)
        titleTable = NeuroTitleVectors.TABLE_VERSION
        dirty = true
        revision++
    }

    private fun Map<String, StoredPlay>.withTitles(read: Map<String, String?>): Map<String, StoredPlay> =
        mapNotNull { (id, kept) ->
            if (id in read) read[id]?.let { id to kept.copy(v = it) } else id to kept
        }.toMap()

    fun watched(): Collection<StoredWatch> = watched.values

    fun watchedById(): Map<String, StoredWatch> = watched

    fun playsById(): Map<String, StoredPlay> = plays

    /** Notes the subjects of a video watched at [watch]'s time, keeping the newest [MAX_WATCHED]; the larger share of two plays stays. */
    fun putWatch(
        videoId: String,
        watch: StoredWatch,
    ) {
        if (videoId.isBlank() || (watch.keys.isEmpty() && watch.words.isEmpty())) return
        val earlier = watched[videoId]
        val kept =
            watch.copy(
                share = maxOf(watch.share, earlier?.share ?: 0f),
                tags = watch.tags.ifEmpty { earlier?.tags.orEmpty() },
                by = watch.by.ifEmpty { earlier?.by.orEmpty() },
            )
        watched = newestWatched(watched + (videoId to kept))
        dirty = true
        revision++
    }

    /** Takes [history] as everything watched so far, read at [now]; empty with [now] 0 forgets it. */
    fun replaceWatched(
        history: Map<String, StoredWatch>,
        now: Long,
    ) {
        watched = newestWatched(history.filter { (id, watch) -> id.isNotBlank() && (watch.keys.isNotEmpty() || watch.words.isNotEmpty()) })
        watchedReadAt = now
        // The interests are others from here on, and a seed was judged against the ones before.
        seeds = emptyMap()
        dirty = true
        revision++
    }

    /** The titles turned down with Not interested that are still held against cards like them at [now] ([NeuroTurnedDown]). */
    fun turnedDown(now: Long = System.currentTimeMillis()): Collection<StoredPlay> =
        turnedDown.values.filter {
            now - it.at <
                NeuroTurnedDown.LASTS_MS
        }

    /** Notes that [videoId] was turned down at [now]; each one lasts its own time, so a subject turned down again stays held. */
    fun putTurnedDown(
        videoId: String,
        packed: String,
        now: Long = System.currentTimeMillis(),
    ) {
        if (videoId.isBlank() || packed.isEmpty()) return
        turnedDown =
            (turnedDown + (videoId to StoredPlay(packed, now)))
                .entries
                .filter { now - it.value.at < NeuroTurnedDown.LASTS_MS }
                .sortedByDescending { it.value.at }
                .take(MAX_TURNED_DOWN)
                .associate { it.key to it.value }
        dirty = true
        revision++
    }

    fun removeTurnedDown(videoId: String) {
        if (videoId !in turnedDown) return
        turnedDown = turnedDown - videoId
        dirty = true
        revision++
    }

    /** What the related lists read on each of the last days brought, by local date. */
    fun seedDays(): Map<String, StoredSeedDay> = seedDays

    /** What the seeds asked in the last [NeuroSeedYield.LASTS_MS] before [now] brought, by seed video id. */
    fun seedYields(now: Long = System.currentTimeMillis()): Map<String, StoredSeedYield> =
        seeds.filterValues { now - it.at < NeuroSeedYield.LASTS_MS }

    /**
     * Notes that the list of [seedId] held [judged] results at [now], [passed] of them for a lane and
     * [ofAnyAge] for a chip. The stored videos are no others for it. Past [NeuroSeedYield.MAX_KEPT] rows
     * the verdicts stay and the newest of the rest.
     */
    fun putSeedYield(
        seedId: String,
        judged: Int,
        passed: Int,
        now: Long = System.currentTimeMillis(),
        ofAnyAge: Int = passed,
    ) {
        if (seedId.isBlank() || judged <= 0) return
        val earlier = seeds[seedId]
        val kept = NeuroSeedYield.next(earlier, judged, passed, ofAnyAge, now) ?: return
        if (judged >=
            NeuroSeedYield.MIN_JUDGED
        ) {
            seedDays = NeuroSeedYield.counted(seedDays, passed, now, NeuroSeedYield.lookOf(earlier, now))
        }
        val live = (seeds + (seedId to kept)).filterValues { now - it.at < NeuroSeedYield.LASTS_MS }
        seeds =
            if (live.size <= NeuroSeedYield.MAX_KEPT) {
                live
            } else {
                live.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, StoredSeedYield>> { NeuroSeedYield.keepRank(it.value, now) }
                            .thenByDescending { it.value.at },
                    ).take(NeuroSeedYield.MAX_KEPT)
                    .associate { it.key to it.value }
            }
        dirty = true
    }

    /** Counts [lists] related lists that came back at [now] too short to tell anything of their seeds. */
    fun countShortSeedLists(
        lists: Int,
        now: Long = System.currentTimeMillis(),
    ) {
        if (lists <= 0) return
        seedDays = NeuroSeedYield.countedShort(seedDays, lists, now)
        dirty = true
    }

    private fun newestWatched(all: Map<String, StoredWatch>): Map<String, StoredWatch> =
        if (all.size <= MAX_WATCHED) {
            all
        } else {
            all.entries
                .sortedByDescending { it.value.at }
                .take(MAX_WATCHED)
                .associate { it.key to it.value }
        }

    /** Puts [change]'s grades in place of the ones kept; false when they are the same. */
    fun updateGrades(change: (Map<String, StoredGrade>) -> Map<String, StoredGrade>): Boolean {
        val next = change(grades)
        if (next == grades) return false
        grades = next
        dirty = true
        return true
    }

    /** Persists the in-memory index if it changed; callers debounce. */
    suspend fun persistIfDirty() {
        if (!dirty || !persisted) return
        dirty = false
        withContext(Dispatchers.IO) {
            try {
                val snapshot = index()
                contentDataStore.updateData { snapshot }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist content index", e)
            }
        }
    }

    /** Forgets all that was learned. The [grades] stay: they correct the watch history, which stays too. */
    suspend fun clear() {
        vectors = emptyMap()
        plays = emptyMap()
        watched = emptyMap()
        watchedReadAt = 0L
        turnedDown = emptyMap()
        titleTable = NeuroTitleVectors.TABLE_VERSION
        seeds = emptyMap()
        seedDays = emptyMap()
        dirty = false
        revision++
        if (!persisted) return
        withContext(Dispatchers.IO) {
            try {
                contentDataStore.updateData { ContentIndex(grades = grades) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear content index", e)
            }
        }
    }
}
