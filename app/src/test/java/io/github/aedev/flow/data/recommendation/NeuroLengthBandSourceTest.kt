/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/** The watch history is read for the length band once, and again only after more plays (#907). */
class NeuroLengthBandSourceTest {
    private val plays = List(40) { NeuroLengthBand.Play(600, 600) }
    private var reads = 0
    private val recent: suspend () -> List<NeuroLengthBand.Play> = {
        reads++
        plays
    }

    @Test
    fun `nothing is learned before the first read`() {
        assertThat(NeuroLengthBandSource().band.learned).isFalse()
    }

    @Test
    fun `the history is read the first time and not again per feed load`() =
        runBlocking<Unit> {
            val source = NeuroLengthBandSource()

            repeat(5) { source.sync(recent) }

            assertThat(reads).isEqualTo(1)
            assertThat(source.band.learned).isTrue()
        }

    @Test
    fun `it is read again once twenty more videos were played`() =
        runBlocking<Unit> {
            val source = NeuroLengthBandSource()
            source.sync(recent)

            repeat(19) { source.played() }
            source.sync(recent)
            assertThat(reads).isEqualTo(1)

            source.played()
            source.sync(recent)
            assertThat(reads).isEqualTo(2)
        }

    @Test
    fun `a cancelled read is tried again`() =
        runBlocking<Unit> {
            val source = NeuroLengthBandSource()

            assertThrows(CancellationException::class.java) { runBlocking { source.sync { throw CancellationException("left") } } }
            source.sync(recent)

            assertThat(reads).isEqualTo(1)
            assertThat(source.band.learned).isTrue()
        }

    @Test
    fun `a failed read keeps the band it had and waits for more plays`() =
        runBlocking<Unit> {
            val source = NeuroLengthBandSource()
            source.sync(recent)
            repeat(20) { source.played() }

            source.sync { error("no database") }
            source.sync(recent)

            assertThat(source.band.learned).isTrue()
            assertThat(reads).isEqualTo(1)
        }

    @Test
    fun `a history that was cleared unlearns the band`() =
        runBlocking<Unit> {
            val source = NeuroLengthBandSource()
            source.sync(recent)
            repeat(20) { source.played() }

            source.sync { emptyList() }

            assertThat(source.band.learned).isFalse()
        }
}
