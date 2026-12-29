/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The interests follow the title-reading switch: rebuilt when it goes on, the earlier ones back when it goes off (#907). */
class NeuroTitleInterestsTest {
    private val subjects = NeuroSubjects(NeuroTokenizer())
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val storage: NeuroStorage = mockk(relaxed = true)
    private val interests = NeuroTitleInterests(storage, store)

    private val before =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("old" to 0.9)),
            preferredTopics = setOf("Baking"),
            blockedTopics = setOf("blocked topic"),
            hasCompletedOnboarding = true,
            idfTotalDocuments = 300,
            languageProfile = "en",
        )
    private val learnedBrain = UserBrain(globalVector = ContentVector(topics = mapOf("sourdough bread" to 0.7)), idfTotalDocuments = 999)

    private var liveBrain = before
    private var adoptedLexicon: SubjectLexicon? = null
    private var historyReads = 0
    private val asides = ArrayList<Aside>()

    private class Aside(
        val start: UserBrain,
        val picks: Set<String>,
        val rows: List<WatchedRow>,
        val lexicon: SubjectLexicon,
    )

    private val learnAside: LearnAside = { start, picks, rows, lexicon ->
        asides += Aside(start, picks, rows, lexicon)
        learnedBrain
    }

    private val adopt: AdoptBrain = { lexicon, next ->
        next(liveBrain)?.let {
            liveBrain = it
            adoptedLexicon = lexicon
        }
    }

    private fun rows(
        count: Int,
        firstDay: Int = 1,
        position: Long = 540_000L,
    ) = NeuroTitleRebuild.rows(
        List(count) {
            VideoHistoryEntry(
                videoId = "v${firstDay + it}",
                position = position,
                duration = 600_000L,
                timestamp = (firstDay + it) * DAY,
                title = if (it % 2 == 0) "Sourdough bread for beginners" else "My sourdough bread failed again",
                thumbnailUrl = "",
            )
        },
    )

    private suspend fun sync(
        wanted: Boolean,
        history: List<WatchedRow>,
    ) = interests.sync(
        wanted = wanted,
        history = {
            historyReads++
            history
        },
        subjects = subjects,
        live = { liveBrain },
        learnAside = learnAside,
        adopt = adopt,
    )

    @Test
    fun `switched off and never rebuilt, nothing is read or changed`() =
        runBlocking<Unit> {
            sync(wanted = false, rows(60))

            assertThat(historyReads).isEqualTo(0)
            assertThat(liveBrain).isSameInstanceAs(before)
            assertThat(asides).isEmpty()
        }

    @Test
    fun `switching on learns the interests again and puts them in place`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true

            sync(wanted = true, rows(60))

            assertThat(liveBrain.globalVector).isEqualTo(learnedBrain.globalVector)
            assertThat(adoptedLexicon!!.phrases).containsExactly("sourdough bread")
            assertThat(store.watchedReadAt).isGreaterThan(0L)
            assertThat(store.watched()).hasSize(60)
        }

    @Test
    fun `the rebuild starts empty, with the viewer's picks and the subjects read from the history`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true

            sync(wanted = true, rows(60))

            val aside = asides.single()
            assertThat(aside.start.globalVector.topics).isEmpty()
            assertThat(aside.start.preferredTopics).isEmpty()
            assertThat(aside.start.idfTotalDocuments).isEqualTo(300)
            assertThat(aside.picks).containsExactly("Baking")
            assertThat(aside.rows).hasSize(60)
            assertThat(aside.lexicon.phrases).containsExactly("sourdough bread")
        }

    @Test
    fun `the brain from before is kept before it is replaced, and what the viewer set is carried over`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true

            sync(wanted = true, rows(60))

            coVerify(exactly = 1) { storage.keepCopyBeforeTitles(before) }
            assertThat(liveBrain.preferredTopics).containsExactly("Baking")
            assertThat(liveBrain.blockedTopics).containsExactly("blocked topic")
            assertThat(liveBrain.hasCompletedOnboarding).isTrue()
            assertThat(liveBrain.idfTotalDocuments).isEqualTo(300)
        }

    @Test
    fun `a brain already kept from an earlier rebuild is not written over`() =
        runBlocking<Unit> {
            coEvery { storage.hasCopyBeforeTitles() } returns true

            sync(wanted = true, rows(60))

            coVerify(exactly = 0) { storage.keepCopyBeforeTitles(any()) }
            assertThat(liveBrain.globalVector).isEqualTo(learnedBrain.globalVector)
            assertThat(store.watchedReadAt).isGreaterThan(0L)
        }

    @Test
    fun `when the brain from before cannot be kept nothing changes`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns false

            sync(wanted = true, rows(60))

            assertThat(liveBrain).isSameInstanceAs(before)
            assertThat(adoptedLexicon).isNull()
            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(store.watched()).isEmpty()
        }

    @Test
    fun `a history with too few watched videos is left alone and not read again`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true

            sync(wanted = true, rows(NeuroTitleRebuild.MIN_WATCHED - 1))
            sync(wanted = true, rows(60))

            assertThat(historyReads).isEqualTo(1)
            assertThat(liveBrain).isSameInstanceAs(before)
            assertThat(asides).isEmpty()
            coVerify(exactly = 0) { storage.keepCopyBeforeTitles(any()) }
        }

    @Test
    fun `videos only sampled do not count toward enough history`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true

            sync(wanted = true, rows(60, position = 30_000L))

            assertThat(liveBrain).isSameInstanceAs(before)
        }

    @Test
    fun `once rebuilt, a switch still on reads nothing more`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            sync(wanted = true, rows(60))
            val rebuilt = liveBrain

            sync(wanted = true, rows(80))

            assertThat(historyReads).isEqualTo(1)
            assertThat(liveBrain).isSameInstanceAs(rebuilt)
        }

    @Test
    fun `switching off brings back the brain from before with what was watched since`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            sync(wanted = true, rows(60))
            val readAt = store.watchedReadAt
            coEvery { storage.copyBeforeTitles() } returns before
            asides.clear()
            val since =
                rows(3).map {
                    WatchedRow(
                        io.github.aedev.flow.data.model.Video(
                            id = "new-${it.video.id}",
                            title = it.video.title,
                            channelName = "",
                            channelId = "",
                            thumbnailUrl = "",
                            duration = 600,
                            viewCount = 0L,
                            uploadDate = "",
                            timestamp =
                                readAt + it.video.timestamp,
                        ),
                        it.positionMs,
                        it.durationMs,
                    )
                }

            sync(wanted = false, rows(60) + since)

            val aside = asides.single()
            assertThat(aside.start).isSameInstanceAs(before)
            assertThat(aside.picks).isEmpty()
            assertThat(aside.rows.map { it.video.id }).containsExactlyElementsIn(since.map { it.video.id })
            assertThat(aside.lexicon.isEmpty).isTrue()
            assertThat(adoptedLexicon!!.isEmpty).isTrue()
            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(store.watched()).isEmpty()
            coVerify(exactly = 1) { storage.deleteCopyBeforeTitles() }
        }

    @Test
    fun `picks and blocks made while it was on stay after switching off`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            sync(wanted = true, rows(60))
            liveBrain =
                liveBrain.copy(preferredTopics = setOf("Baking", "Climbing"), blockedTopics = setOf("blocked topic", "newly blocked"))
            coEvery { storage.copyBeforeTitles() } returns before

            sync(wanted = false, rows(60))

            assertThat(liveBrain.preferredTopics).containsExactly("Baking", "Climbing")
            assertThat(liveBrain.blockedTopics).containsExactly("blocked topic", "newly blocked")
            assertThat(liveBrain.globalVector).isEqualTo(learnedBrain.globalVector)
        }

    @Test
    fun `with no brain kept from before, switching off keeps the interests and stops reading titles`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            sync(wanted = true, rows(60))
            val rebuilt = liveBrain
            coEvery { storage.copyBeforeTitles() } returns null
            asides.clear()

            sync(wanted = false, rows(60))

            assertThat(liveBrain).isSameInstanceAs(rebuilt)
            assertThat(asides).isEmpty()
            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(adoptedLexicon!!.isEmpty).isTrue()
        }

    @Test
    fun `switching on again after off rebuilds again`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            coEvery { storage.copyBeforeTitles() } returns before
            sync(wanted = true, rows(60))
            sync(wanted = false, rows(60))

            sync(wanted = true, rows(60))

            assertThat(store.watchedReadAt).isGreaterThan(0L)
            assertThat(adoptedLexicon!!.phrases).containsExactly("sourdough bread")
            coVerify(exactly = 2) { storage.keepCopyBeforeTitles(any()) }
        }

    @Test
    fun `a rebuild that fails leaves the interests as they were and can be tried again`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            val failing: LearnAside = { _, _, _, _ -> error("no memory") }

            interests.sync(true, { rows(60) }, subjects, { liveBrain }, failing, adopt)
            assertThat(liveBrain).isSameInstanceAs(before)
            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(NeuroTitleInterests.rebuilding.value).isFalse()

            sync(wanted = true, rows(60))
            assertThat(liveBrain.globalVector).isEqualTo(learnedBrain.globalVector)
        }

    @Test
    fun `the rebuilding flag is up only while the work runs`() =
        runBlocking<Unit> {
            coEvery { storage.keepCopyBeforeTitles(any()) } returns true
            val seen = ArrayList<Boolean>()
            val watching: LearnAside = { _, _, _, _ ->
                seen += NeuroTitleInterests.rebuilding.value
                learnedBrain
            }

            interests.sync(true, { rows(60) }, subjects, { liveBrain }, watching, adopt)

            assertThat(seen).containsExactly(true)
            assertThat(NeuroTitleInterests.rebuilding.value).isFalse()
        }

    private companion object {
        const val DAY = 86_400_000L
    }
}
