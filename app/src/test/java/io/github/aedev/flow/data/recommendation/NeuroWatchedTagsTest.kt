/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.mockk.mockk
import org.junit.Test

/** A watched video keeps its title's words and its creator tags, so a later rebuild can learn from them (#907). */
class NeuroWatchedTagsTest {
    private val subjects = NeuroSubjects(NeuroTokenizer())

    private fun row(
        id: String,
        title: String = "Sourdough bread for beginners",
        position: Long = 540_000L,
    ) = NeuroTitleRebuild
        .rows(
            listOf(
                VideoHistoryEntry(
                    videoId = id,
                    position = position,
                    duration = 600_000L,
                    timestamp = DAY,
                    title = title,
                    thumbnailUrl = "",
                    channelName = "Channel",
                    channelId = "ch",
                    isMusic = false,
                    isShort = false,
                    isLocal = false,
                ),
            ),
        ).single()

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    @Test
    fun `the first dozen tags are kept, trimmed, once each`() {
        val tags = listOf(" baking ", "baking", "", "   ") + List(20) { "tag $it" }

        val kept = NeuroTitleRebuild.keptTags(tags)

        assertThat(kept).hasSize(12)
        assertThat(kept.take(3)).containsExactly("baking", "tag 0", "tag 1").inOrder()
    }

    @Test
    fun `a tag longer than a phrase is not kept`() {
        assertThat(NeuroTitleRebuild.keptTags(listOf("x".repeat(41), "x".repeat(40)))).containsExactly("x".repeat(40))
    }

    @Test
    fun `a history row takes the tags stored for its video`() {
        val stored = mapOf("a" to NeuroContentStore.StoredWatch(listOf("sourdough bread"), 0.9f, DAY, tags = listOf("baking", "bread")))

        val rows = NeuroTitleRebuild.withTags(listOf(row("a"), row("b")), stored)

        assertThat(rows.first().video.tags).containsExactly("baking", "bread").inOrder()
        assertThat(rows.first().share).isEqualTo(row("a").share)
        assertThat(rows.last().video.tags).isEmpty()
    }

    @Test
    fun `reading keeps the title's other words beside its subjects`() {
        val reading = NeuroTitleRebuild.read(listOf(row("a")), subjects, DAY) { listOf("beginn", "bread") }

        assertThat(reading.watched.getValue("a").words).containsExactly("beginn", "bread").inOrder()
    }

    @Test
    fun `a title with words but no subject the rules can read is still kept`() {
        val reading = NeuroTitleRebuild.read(listOf(row("a", title = "!!!")), subjects, DAY) { listOf("oven") }

        assertThat(reading.watched.getValue("a").keys).isEmpty()
        assertThat(reading.watched.getValue("a").words).containsExactly("oven")
    }

    @Test
    fun `reading without a word reader keeps no words`() {
        val reading = NeuroTitleRebuild.read(listOf(row("a")), subjects, DAY)

        assertThat(reading.watched.getValue("a").words).isEmpty()
    }

    @Test
    fun `the store keeps a watch that has only words`() {
        val store = store()

        store.putWatch("a", NeuroContentStore.StoredWatch(emptyList(), 0.9f, DAY, words = listOf("oven")))
        store.putWatch("b", NeuroContentStore.StoredWatch(emptyList(), 0.9f, DAY))

        assertThat(store.watchedById().keys).containsExactly("a")
    }

    @Test
    fun `watching a video again keeps the tags it was first stored with`() {
        val store = store()
        store.putWatch("a", NeuroContentStore.StoredWatch(listOf("rye loaf"), 0.4f, DAY, tags = listOf("baking")))

        store.putWatch("a", NeuroContentStore.StoredWatch(listOf("rye loaf"), 0.9f, 2 * DAY))

        assertThat(store.watchedById().getValue("a").tags).containsExactly("baking")
        assertThat(store.watchedById().getValue("a").share).isEqualTo(0.9f)
    }

    @Test
    fun `newer tags replace the stored ones`() {
        val store = store()
        store.putWatch("a", NeuroContentStore.StoredWatch(listOf("rye loaf"), 0.4f, DAY, tags = listOf("baking")))

        store.putWatch("a", NeuroContentStore.StoredWatch(listOf("rye loaf"), 0.9f, 2 * DAY, tags = listOf("bread")))

        assertThat(store.watchedById().getValue("a").tags).containsExactly("bread")
    }

    @Test
    fun `the plays are given by video`() {
        val store = store()
        store.putPlay("a", "packed", DAY)

        assertThat(store.playsById().keys).containsExactly("a")
    }

    @Test
    fun `a rebuild carries the tag links learned before it and takes the stronger of two`() {
        val live = UserBrain(tagAffinities = mapOf("baking|bread" to 0.6, "oven|bread" to 0.2), preferredTopics = setOf("Baking"))
        val learned = UserBrain(tagAffinities = mapOf("oven|bread" to 0.5, "rye|loaf" to 0.3))

        val rebuilt = NeuroTitleRebuild.rebuilt(live, learned)

        assertThat(rebuilt.tagAffinities).containsExactly("baking|bread", 0.6, "oven|bread", 0.5, "rye|loaf", 0.3)
        assertThat(rebuilt.preferredTopics).containsExactly("Baking")
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
