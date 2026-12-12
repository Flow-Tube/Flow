/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.engagement

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Mark as watched teaches the engine the part that was played, not a full watch (#2563). */
class MarkWatchedLearningTest {
    @Test
    fun `a video never played teaches nothing`() {
        assertThat(playedFraction(positionMs = null, durationMs = null)).isNull()
        assertThat(playedFraction(positionMs = 0L, durationMs = 600_000L)).isNull()
    }

    @Test
    fun `a video of unknown length teaches nothing`() {
        assertThat(playedFraction(positionMs = 30_000L, durationMs = 0L)).isNull()
    }

    @Test
    fun `under a fifth played is not a watch`() {
        assertThat(playedFraction(positionMs = 119_000L, durationMs = 600_000L)).isNull()
    }

    @Test
    fun `from a fifth on, the engine learns the share played`() {
        assertThat(playedFraction(positionMs = 120_000L, durationMs = 600_000L)).isEqualTo(0.2f)
        assertThat(playedFraction(positionMs = 300_000L, durationMs = 600_000L)).isEqualTo(0.5f)
    }

    @Test
    fun `a video already finished teaches a full watch`() {
        assertThat(playedFraction(positionMs = 600_000L, durationMs = 600_000L)).isEqualTo(1f)
        assertThat(playedFraction(positionMs = 650_000L, durationMs = 600_000L)).isEqualTo(1f)
    }
}
