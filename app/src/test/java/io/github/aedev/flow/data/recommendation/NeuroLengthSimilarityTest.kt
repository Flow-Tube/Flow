/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A length fit stands in for the distance between two lengths in the taste score (#907). */
class NeuroLengthSimilarityTest {
    private val user =
        ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.4, "rack" to 0.2), duration = 0.7, pacing = 0.5, complexity = 0.5)
    private val alike = ContentVector(topics = mapOf("zig" to 1.0), duration = 0.4, pacing = 0.5, complexity = 0.5)
    private val apart = ContentVector(topics = mapOf("bread" to 1.0), duration = 0.4, pacing = 0.5, complexity = 0.5)
    private val wide =
        ContentVector(topics = mapOf("zig" to 1.0, "a" to 0.1, "b" to 0.1, "c" to 0.1), duration = 0.4, pacing = 0.5, complexity = 0.5)
    private val prepared = NeuroVectorMath.PreparedVector(user)
    private val today = 1.0 - (0.7 - 0.4)

    @Test
    fun `without a fit the score is the distance between the two lengths, as before`() {
        val plain = NeuroVectorMath.calculateCosineSimilarity(user, alike)

        assertThat(NeuroVectorMath.calculateCosineSimilarity(user, alike, null)).isEqualTo(plain)
        assertThat(NeuroVectorMath.calculateCosineSimilarity(user, alike, today)).isWithin(1e-12).of(plain)
    }

    @Test
    fun `a fit moves the score by its weight`() {
        val plain = NeuroVectorMath.calculateCosineSimilarity(user, alike)

        assertThat(NeuroVectorMath.calculateCosineSimilarity(user, alike, 1.0) - plain)
            .isWithin(1e-12)
            .of(NeuroVectorMath.DURATION_SIMILARITY_WEIGHT * (1.0 - today))
        assertThat(NeuroVectorMath.calculateCosineSimilarity(user, alike, 0.0) - plain)
            .isWithin(1e-12)
            .of(-NeuroVectorMath.DURATION_SIMILARITY_WEIGHT * today)
    }

    @Test
    fun `the prepared and the plain form agree with a fit`() {
        listOf(alike, apart, wide).forEach { content ->
            listOf(null, 0.0, 0.3, 1.0).forEach { fit ->
                assertThat(NeuroVectorMath.calculateCosineSimilarity(prepared, content, fit))
                    .isWithin(1e-12)
                    .of(NeuroVectorMath.calculateCosineSimilarity(user, content, fit))
            }
        }
    }

    @Test
    fun `with no shared topic the fit is damped like the rest`() {
        val full = NeuroVectorMath.calculateCosineSimilarity(prepared, apart, 1.0)
        val none = NeuroVectorMath.calculateCosineSimilarity(prepared, apart, 0.0)

        assertThat(full - none).isWithin(1e-12).of(NeuroVectorMath.DURATION_SIMILARITY_WEIGHT * NeuroVectorMath.SCALAR_ONLY_DAMP)
    }

    @Test
    fun `a video with no topics is scored on the fit too`() {
        val empty = ContentVector(duration = 0.4, pacing = 0.5, complexity = 0.5)

        assertThat(NeuroVectorMath.calculateCosineSimilarity(prepared, empty, 1.0))
            .isGreaterThan(NeuroVectorMath.calculateCosineSimilarity(prepared, empty, 0.0))
    }
}
