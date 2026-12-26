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
) {
    companion object {
        private const val TAG = "FlowNeuroEngine"
        private const val MAX_ENTRIES = 1500
        private const val MAX_PLAYS = NeuroLiveInterests.MAX_PLAYS
        private const val TOPICS_PER_ENTRY = 12
    }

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

    @Serializable
    data class ContentIndex(
        val vectors: Map<String, StoredVector> = emptyMap(),
        val keySpec: Int = 0,
        /** Kept only while title reading is switched on in Diagnostics. */
        val plays: Map<String, StoredPlay> = emptyMap(),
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
    private var dirty = false

    /** Changes whenever the stored videos do, so what was built from them can be kept until then. */
    @Volatile
    var revision = 0
        private set

    suspend fun load() {
        withContext(Dispatchers.IO) {
            try {
                val index = contentDataStore.data.first()
                // Vectors keyed by an older key spec hold chance pairs; videos refill it as they are opened (#907).
                if (index.keySpec < NeuroKeySpec.VERSION) {
                    vectors = emptyMap()
                    dirty = index.vectors.isNotEmpty()
                } else {
                    vectors = index.vectors
                }
                plays = index.plays
                revision++
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load content index", e)
            }
        }
    }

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

    fun plays(): Collection<StoredPlay> = plays.values

    /** Records that [videoId] was played at [now], keeping the newest [MAX_PLAYS]. */
    fun putPlay(
        videoId: String,
        packed: String,
        now: Long = System.currentTimeMillis(),
    ) {
        if (videoId.isBlank() || packed.isEmpty()) return
        val updated = plays.toMutableMap()
        updated[videoId] = StoredPlay(packed, now)
        plays =
            if (updated.size > MAX_PLAYS) {
                updated.entries
                    .sortedByDescending { it.value.at }
                    .take(MAX_PLAYS)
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
                .take(MAX_PLAYS)
                .associate { it.key to it.value }
        dirty = true
        revision++
    }

    /** Persists the in-memory index if it changed; callers debounce. */
    suspend fun persistIfDirty() {
        if (!dirty) return
        dirty = false
        withContext(Dispatchers.IO) {
            try {
                val snapshot = vectors
                val playSnapshot = plays
                contentDataStore.updateData { ContentIndex(snapshot, NeuroKeySpec.VERSION, playSnapshot) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist content index", e)
            }
        }
    }

    suspend fun clear() {
        vectors = emptyMap()
        plays = emptyMap()
        dirty = false
        revision++
        withContext(Dispatchers.IO) {
            try {
                contentDataStore.updateData { ContentIndex() }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear content index", e)
            }
        }
    }
}
