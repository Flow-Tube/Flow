/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** The lengths a viewer watches, learned from their own plays (#907). */
class NeuroLengthBandTest {
    private fun play(
        minutes: Int,
        watchedMinutes: Int = minutes,
    ) = NeuroLengthBand.Play(minutes * 60, watchedMinutes * 60)

    private fun video(
        seconds: Int,
        isShort: Boolean = false,
        isLive: Boolean = false,
    ) = Video(
        id = "v$seconds",
        title = "t",
        channelName = "",
        channelId = "",
        thumbnailUrl = "",
        duration = seconds,
        viewCount = 0L,
        uploadDate = "",
        isShort = isShort,
        isLive = isLive,
    )

    /** One hundred plays: ten each of ten lengths from ten minutes to a hundred, all watched through. */
    private val even = NeuroLengthBand.of((1..10).flatMap { step -> List(10) { play(step * 10) } })

    @Test
    fun `nothing is learned from fewer plays than the minimum`() {
        val band = NeuroLengthBand.of(List(NeuroLengthBand.MIN_PLAYS - 1) { play(10) })

        assertThat(band.learned).isFalse()
        assertThat(band.fit(600)).isNull()
        assertThat(band.fitOf(video(60))).isNull()
        assertThat(band.isRare(video(60))).isFalse()
        assertThat(band.edges()).isNull()
    }

    @Test
    fun `the minimum number of plays is enough`() {
        assertThat(NeuroLengthBand.of(List(NeuroLengthBand.MIN_PLAYS) { play(10) }).fit(600)).isEqualTo(1.0)
    }

    @Test
    fun `no plays learn nothing`() {
        assertThat(NeuroLengthBand.NONE.learned).isFalse()
        assertThat(NeuroLengthBand.of(emptyList()).fit(600)).isNull()
    }

    @Test
    fun `a play of a video of a minute or less is not counted`() {
        val band = NeuroLengthBand.of(List(40) { NeuroLengthBand.Play(60, 60) })

        assertThat(band.learned).isFalse()
    }

    @Test
    fun `a play watched for under a minute is not counted`() {
        val band = NeuroLengthBand.of(List(40) { NeuroLengthBand.Play(600, 59) } + List(29) { play(10) })

        assertThat(band.learned).isFalse()
    }

    @Test
    fun `a length the viewer watches fits fully`() {
        listOf(10, 25, 50, 90).forEach { assertThat(even.fit(it * 60)).isEqualTo(1.0) }
    }

    @Test
    fun `a video shorter than every play does not fit at all`() {
        assertThat(even.fit(120)).isEqualTo(0.0)
    }

    @Test
    fun `under the short edge the fit falls with the share of plays that short`() {
        val band = NeuroLengthBand.of(List(5) { play(2) } + List(95) { play(20) })

        assertThat(band.fit(120)).isWithin(1e-9).of(0.5)
        assertThat(band.fit(119)).isEqualTo(0.0)
        assertThat(band.fit(600)).isWithin(1e-9).of(0.5)
        assertThat(band.fit(1200)).isEqualTo(1.0)
    }

    @Test
    fun `past the long edge the fit falls with the share of watched time in videos that long`() {
        val band = NeuroLengthBand.of(List(95) { play(10) } + List(5) { play(100, watchedMinutes = 10) })

        assertThat(band.fit(600)).isEqualTo(1.0)
        assertThat(band.fit(601)).isWithin(1e-9).of(0.5)
        assertThat(band.fit(6000)).isWithin(1e-9).of(0.5)
        assertThat(band.fit(6001)).isEqualTo(0.0)
    }

    @Test
    fun `a viewer who spends their time in long videos has no long edge within them`() {
        val band = NeuroLengthBand.of(List(60) { play(10) } + List(40) { play(120) })

        assertThat(band.fit(7200)).isEqualTo(1.0)
        assertThat(band.fit(3600)).isEqualTo(1.0)
    }

    @Test
    fun `one stream left running does not speak for every long video`() {
        val plays = List(99) { play(10) }
        val capped = NeuroLengthBand.of(plays + NeuroLengthBand.Play(86_400, 86_400))

        val share = NeuroLengthBand.MAX_WATCHED_SECONDS / (99 * 600.0 + NeuroLengthBand.MAX_WATCHED_SECONDS)
        assertThat(capped.fit(3600)).isWithin(1e-9).of(minOf(1.0, share / NeuroLengthBand.EDGE))
    }

    @Test
    fun `watched time never counts for more than the video's length`() {
        val band = NeuroLengthBand.of(List(99) { play(10) } + NeuroLengthBand.Play(1200, 999_999))

        assertThat(band.fit(1200)).isWithin(1e-9).of(1200 / (99 * 600.0 + 1200) / NeuroLengthBand.EDGE)
    }

    @Test
    fun `a live or unknown length fits`() {
        assertThat(even.fit(0)).isEqualTo(1.0)
        assertThat(even.fitOf(video(0, isLive = true))).isEqualTo(1.0)
    }

    @Test
    fun `a Short is not judged by the band`() {
        assertThat(even.fitOf(video(45, isShort = true))).isNull()
        assertThat(even.isRare(video(45, isShort = true))).isFalse()
    }

    @Test
    fun `a length under half fit is rare`() {
        val band = NeuroLengthBand.of(List(4) { play(2) } + List(96) { play(20) })

        assertThat(band.isRare(video(120))).isTrue()
        assertThat(band.isRare(video(1200))).isFalse()
        assertThat(band.isRare(video(0, isLive = true))).isFalse()
    }

    @Test
    fun `the edges are the shortest and longest watched lengths that fit fully`() {
        assertThat(even.edges()).isEqualTo(600 to 6000)
        assertThat(NeuroLengthBand.of(List(5) { play(2) } + List(95) { play(20) }).edges()).isEqualTo(1200 to 1200)
    }

    @Test
    fun `plays in any order learn the same band`() {
        val plays = (1..10).flatMap { step -> List(10) { play(step * 10) } }

        assertThat(
            NeuroLengthBand.of(plays.reversed()).fit(300),
        ).isEqualTo(NeuroLengthBand.of(plays.shuffled(java.util.Random(7))).fit(300))
    }
}
