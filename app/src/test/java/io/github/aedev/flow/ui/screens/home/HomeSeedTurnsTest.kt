/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** The related lane takes its cards seed by seed in turn, so one watched video's list cannot fill it (#907). */
class HomeSeedTurnsTest {
    private fun video(id: String) =
        Video(
            id = id,
            title = "Video $id",
            channelName = "Channel $id",
            channelId = "channel-$id",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )

    private fun ranked(vararg ids: String) = ids.map(::video)

    /** Each id is `<seed>-<n>`. */
    private fun metadata(videos: List<Video>) =
        videos.associate { video ->
            video.id to
                GraphCandidate(
                    video,
                    seedId = video.id.substringBefore('-'),
                    seedScore = 1.0,
                    graphRank = 0,
                    seedCluster = "misc",
                    seedResultCount = 20,
                )
        }

    private fun inTurn(vararg ids: String): List<String> = ranked(*ids).let { seedsInTurn(it, metadata(it)).map(Video::id) }

    @Test
    fun `a seed that ranks first everywhere still shares the lane`() {
        assertThat(inTurn("a-1", "a-2", "a-3", "a-4", "b-1", "c-1", "b-2"))
            .containsExactly("a-1", "b-1", "c-1", "a-2", "b-2", "a-3", "a-4")
            .inOrder()
    }

    @Test
    fun `the first cards come from as many seeds as there are`() {
        val order = inTurn("a-1", "a-2", "a-3", "a-4", "a-5", "a-6", "a-7", "a-8", "b-1", "c-1", "d-1", "e-1", "f-1")

        assertThat(order.take(6).map { it.substringBefore('-') }).containsExactly("a", "b", "c", "d", "e", "f")
    }

    @Test
    fun `the best card stays first and each seed keeps its own order`() {
        val order = inTurn("b-1", "a-1", "b-2", "a-2", "a-3", "b-3")

        assertThat(order.first()).isEqualTo("b-1")
        assertThat(order.filter { it.startsWith("a") }).containsExactly("a-1", "a-2", "a-3").inOrder()
        assertThat(order.filter { it.startsWith("b") }).containsExactly("b-1", "b-2", "b-3").inOrder()
    }

    @Test
    fun `nothing is dropped or repeated`() {
        val ids = arrayOf("a-1", "b-1", "a-2", "a-3", "c-1", "b-2", "a-4", "c-2", "a-5")

        assertThat(inTurn(*ids)).containsExactlyElementsIn(ids)
    }

    @Test
    fun `a seed that runs out leaves its turns to the others`() {
        assertThat(inTurn("a-1", "a-2", "a-3", "a-4", "b-1")).containsExactly("a-1", "b-1", "a-2", "a-3", "a-4").inOrder()
    }

    @Test
    fun `one seed keeps the order it was ranked in`() {
        assertThat(inTurn("a-3", "a-1", "a-2", "a-4")).containsExactly("a-3", "a-1", "a-2", "a-4").inOrder()
    }

    @Test
    fun `a card no seed is known for takes a turn of its own`() {
        val videos = ranked("a-1", "a-2", "stray", "a-3")
        val known = metadata(videos) - "stray"

        assertThat(seedsInTurn(videos, known).map(Video::id)).containsExactly("a-1", "stray", "a-2", "a-3").inOrder()
    }

    @Test
    fun `two cards or fewer stay as they are`() {
        assertThat(inTurn("a-1", "a-2")).containsExactly("a-1", "a-2").inOrder()
        assertThat(inTurn()).isEmpty()
    }
}
