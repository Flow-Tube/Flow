/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** A video about one of the viewer's stronger interests passes a lane's floor even when the overlap score is under it (#907). */
class NeuroStrongInterestTest {
    /** A long tail of small interests, as a full set has: it is what pulls the overlap score down. */
    private val tail = (1..290).associate { "tail$it" to 0.045 }
    private val interests = mapOf("anime" to 0.26, "claud" to 0.12, "code" to 0.24, "laptop" to 0.04, "world" to 0.3) + tail
    private val user = NeuroVectorMath.PreparedVector(ContentVector(topics = interests))
    private val loose = setOf("world")
    private val specificity: (String) -> Double = { key -> if (key in loose) 0.05 else 1.0 }

    private fun vector(vararg topics: Pair<String, Double>) = ContentVector(topics = mapOf(*topics))

    private fun carries(vararg topics: Pair<String, Double>) = NeuroStrongInterest.carries(user, vector(*topics), specificity)

    @Test
    fun `a strong interest that carries the video passes`() {
        assertThat(carries("claud" to 0.5, "advic" to 0.6, "tip" to 0.6)).isTrue()
    }

    @Test
    fun `a joined phrase counts for the strong word it is built on`() {
        assertThat(carries("anime recap" to 0.6, "girl" to 0.5, "mysteri" to 0.5)).isTrue()
        assertThat(carries("vibe code" to 0.56, "perplex" to 0.6)).isTrue()
    }

    @Test
    fun `a weak interest does not pass, however much of the video it carries`() {
        assertThat(carries("laptop" to 0.9, "tablet" to 0.3)).isFalse()
        assertThat(carries("laptop stand" to 0.9)).isFalse()
    }

    @Test
    fun `a passing mention of a strong interest does not pass`() {
        assertThat(carries("claud" to 0.1, "wild" to 0.7, "peopl" to 0.7)).isFalse()
    }

    @Test
    fun `a loose word does not pass, strong as it is`() {
        assertThat(carries("world" to 0.6, "armwrestl" to 0.5)).isFalse()
    }

    @Test
    fun `a video on nothing the viewer is into does not pass`() {
        assertThat(carries("belt" to 0.6, "undercov" to 0.6)).isFalse()
        assertThat(NeuroStrongInterest.carries(user, ContentVector(), specificity)).isFalse()
    }

    @Test
    fun `a word that only looks like a strong one does not count`() {
        assertThat(carries("animecon" to 0.9)).isFalse()
        assertThat(carries("decode ring" to 0.9)).isFalse()
    }

    @Test
    fun `no specificity given counts every key as specific`() {
        assertThat(NeuroStrongInterest.carries(user, vector("world" to 0.6, "armwrestl" to 0.5))).isTrue()
    }

    @Test
    fun `the lane floor keeps such a video and still drops the others`() {
        val about = video("about") to vector("anime recap" to 0.6, "girl" to 0.5, "mysteri" to 0.5)
        val mention = video("mention") to vector("claud" to 0.1, "wild" to 0.7, "peopl" to 0.7)
        val nothing = video("nothing") to vector("belt" to 0.6, "undercov" to 0.6)
        listOf(about, mention, nothing).forEach { (_, vector) ->
            assertThat(NeuroVectorMath.topicSimilarity(user, vector, specificity)).isLessThan(NeuroScoring.LANE_RELEVANCE_FLOOR)
        }

        val kept =
            NeuroScoring.keepRelevant(
                listOf(about, mention, nothing),
                user,
                NeuroScoring.LANE_RELEVANCE_FLOOR,
                emptySet(),
                emptyMap(),
                specificity,
            )

        assertThat(kept.map { it.first.id }).containsExactly("about")
    }

    private fun video(id: String) =
        Video(
            id = id,
            title = "Video $id",
            channelName = "Channel",
            channelId = "channel-$id",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )
}
