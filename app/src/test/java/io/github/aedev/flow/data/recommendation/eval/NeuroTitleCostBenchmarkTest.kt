/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation.eval

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroTitleReader
import io.github.aedev.flow.data.recommendation.NeuroTokenizer
import org.junit.Test
import java.io.File

/**
 * What reading one title by grammar rules ([NeuroTitleReader]) costs. Writes
 * app/build/reports/neuro-benchmark/title-cost.txt.
 */
class NeuroTitleCostBenchmarkTest {
    private val reader = NeuroTitleReader(NeuroTokenizer())

    @Test
    fun `title reading cost per call`() {
        val titles = RealTitleCorpus.titles + NeuroLearningBenchmark.pool().map { it.title }
        var sink = 0
        repeat(CALLS) { sink += reader.read(titles[it % titles.size]).hashCode() }
        val nanos = LongArray(CALLS)
        for (i in 0 until CALLS) {
            val start = System.nanoTime()
            sink += reader.read(titles[i % titles.size]).hashCode()
            nanos[i] = System.nanoTime() - start
        }
        nanos.sort()
        check(sink != Int.MIN_VALUE)
        val medianMicros = nanos[CALLS / 2] / 1_000.0
        val p95Micros = nanos[CALLS * 95 / 100] / 1_000.0

        File("build/reports/neuro-benchmark").apply { mkdirs() }.resolve("title-cost.txt").writeText(
            "title reading: median %.2f us, p95 %.2f us, %d titles%n".format(medianMicros, p95Micros, titles.size),
        )
        assertThat(medianMicros).isLessThan(MEDIAN_CEILING_MICROS)
    }

    private companion object {
        const val CALLS = 20_000
        const val MEDIAN_CEILING_MICROS = 100.0
    }
}
