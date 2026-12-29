/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk

/** A real engine over made-up watching, with nothing read from or written to a device. */
internal class SyntheticViewer(
    private val start: UserBrain = brain(),
    private val live: Boolean = false,
) {
    /** The viewer's switch to keep Home close to their interests. */
    var narrow = false
    private var titles = false
    private var saved: UserBrain? = null
    val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val storage: NeuroStorage =
        mockk(relaxed = true) {
            coEvery { load() } answers { saved ?: start }
            coEvery { save(any()) } answers { saved = firstArg() }
            coEvery { keepCopyBeforeTitles(any()) } returns true
        }
    private val engine =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { titles },
            liveInterests = { live },
            narrowTaste = { narrow },
        )

    suspend fun started(): FlowNeuroEngine = engine.apply { initialize() }

    /** The engine with title reading switched on and the interests learned again from [rows]. */
    suspend fun rebuilt(rows: List<WatchedRow> = history()): FlowNeuroEngine {
        started()
        titles = true
        engine.syncTitleInterests { rows }
        return engine
    }

    companion object {
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 24 * HOUR_MS

        /** Five videos of one subject. */
        val BREAD =
            listOf(
                "Sourdough Bread for Beginners",
                "My Sourdough Bread Failed Again",
                "Sourdough Bread Scoring Tips",
                "Sourdough Bread in a Dutch Oven",
                "Why Sourdough Bread Collapses",
            )

        /** Four subjects, two titles each. */
        val OTHERS =
            listOf(
                "Home Server Rack Tour",
                "I Built a Home Server From an Old Laptop",
                "Elite Gen Episode 4 Review",
                "Elite Gen Finale Explained",
                "Kimi Deck Review",
                "New Kimi Deck Unboxed",
                "Trail Running Shoes Compared",
                "Best Trail Running Shoes This Year",
            )

        fun brain(
            picks: Set<String> = emptySet(),
            blocked: Set<String> = emptySet(),
        ) = UserBrain(
            totalInteractions = 300,
            preferredTopics = picks,
            blockedTopics = blocked,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )

        fun entry(
            id: String,
            title: String,
            channel: String,
            ageHours: Int,
            share: Double = 0.9,
            channelId: String = channel,
        ) = VideoHistoryEntry(
            videoId = id,
            position = (600_000L * share).toLong(),
            duration = 600_000L,
            timestamp = System.currentTimeMillis() - ageHours * HOUR_MS,
            title = title,
            thumbnailUrl = "",
            channelName = channel,
            channelId = channelId,
            isMusic = false,
            isShort = false,
            isLocal = false,
        )

        /** Sixty-one watched rows: [BREAD] once each, [OTHERS] seven times each. */
        fun history(): List<WatchedRow> =
            NeuroTitleRebuild.rows(
                List(BREAD.size) { entry("s$it", BREAD[it], "Bakery", 30 - it) } +
                    List(56) { entry("v$it", OTHERS[it % OTHERS.size], "Workbench", 100 - it) },
            )

        fun card(
            id: String,
            title: String,
            channelId: String,
            channel: String = channelId,
        ) = Video(
            id = id,
            title = title,
            channelName = channel,
            channelId = channelId,
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )

        /** What the engine keeps of a topic [videos] different videos brought, the first of them 40 days ago. */
        fun seen(videos: Int) =
            TopicEvidence(
                positiveSignals = videos * 2,
                watchSignals = videos,
                positiveScore = videos * 1.7,
                videoIds = List(videos) { "e$it" }.toSet(),
                channelIds = setOf("UCsynthetic"),
                firstSeenAt = System.currentTimeMillis() - 40 * DAY_MS,
                lastSeenAt = System.currentTimeMillis() - DAY_MS,
            )
    }
}
