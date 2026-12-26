/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Which start the watch page reads as the player's own, not the viewer's (#2563). */
class SelfStartedVideoTest {
    private val selfStarted = SelfStartedVideo()

    @Test
    fun `nothing is self-started before the player advances`() {
        assertThat(selfStarted.startedByItself("a")).isFalse()
    }

    @Test
    fun `the video the player advanced to stays self-started while it reloads`() {
        selfStarted.mark("next")

        assertThat(selfStarted.startedByItself("next")).isTrue()
        assertThat(selfStarted.startedByItself("next")).isTrue()
    }

    @Test
    fun `another video loading drops the mark`() {
        selfStarted.mark("next")

        assertThat(selfStarted.startedByItself("tapped")).isFalse()
        assertThat(selfStarted.startedByItself("next")).isFalse()
    }

    @Test
    fun `an advance that found nothing to play marks nothing`() {
        selfStarted.mark("next")
        selfStarted.mark(null)

        assertThat(selfStarted.startedByItself("next")).isFalse()
    }

    @Test
    fun `a later advance replaces the earlier one`() {
        selfStarted.mark("first")
        selfStarted.mark("second")

        assertThat(selfStarted.startedByItself("second")).isTrue()
    }
}
