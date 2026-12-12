/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/** The shipped table reads a title exactly as the Python reference it was built and measured with. */
class NeuroTitleVectorsTest {
    private val vectors = NeuroTitleVectors()
    private val golden =
        Json
            .parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/neuro/title_vectors_golden.json")).reader().readText())
            .jsonObject

    @Test
    fun `every golden title is cut into the same pieces and lands on the same vector`() {
        val cases = golden.getValue("cases").jsonArray
        assertThat(cases.size).isAtLeast(30)
        for (case in cases) {
            val text =
                case.jsonObject
                    .getValue("text")
                    .jsonPrimitive.content
            val pieces =
                case.jsonObject
                    .getValue("pieces")
                    .jsonArray
                    .map { it.jsonPrimitive.content }
            val expected =
                case.jsonObject
                    .getValue("vector")
                    .jsonArray
                    .map { it.jsonPrimitive.content.toFloat() }
            assertWithMessage(text).that(vectors.pieces(text)).isEqualTo(pieces)
            val vector = vectors.vector(text)
            if (pieces.isEmpty()) {
                assertWithMessage(text).that(vector).isNull()
                continue
            }
            checkNotNull(vector)
            for (i in expected.indices) assertWithMessage("$text [$i]").that(vector[i]).isWithin(1e-4f).of(expected[i])
            val packed =
                checkNotNull(
                    NeuroTitleVectors.unpack(
                        case.jsonObject
                            .getValue("packed")
                            .jsonPrimitive.content,
                    ),
                )
            assertWithMessage(text).that(NeuroTitleVectors.cosine(vector, packed)).isGreaterThan(0.999)
        }
    }

    @Test
    fun `titles on one subject are close and titles on different subjects are not`() {
        for (pair in golden.getValue("pairs").jsonArray) {
            val a =
                checkNotNull(
                    vectors.vector(
                        pair.jsonObject
                            .getValue("a")
                            .jsonPrimitive.content,
                    ),
                )
            val b =
                checkNotNull(
                    vectors.vector(
                        pair.jsonObject
                            .getValue("b")
                            .jsonPrimitive.content,
                    ),
                )
            assertThat(
                NeuroTitleVectors.cosine(a, b),
            ).isWithin(1e-4).of(
                pair.jsonObject
                    .getValue("cosine")
                    .jsonPrimitive.content
                    .toDouble(),
            )
        }
        val server = checkNotNull(vectors.vector("home server laptop"))
        assertThat(
            NeuroTitleVectors.cosine(server, checkNotNull(vectors.vector("Building a tiny home server from an old laptop"))),
        ).isGreaterThan(0.7)
        assertThat(
            NeuroTitleVectors.cosine(server, checkNotNull(vectors.vector("Slow cooked lamb shoulder | Sunday roast"))),
        ).isLessThan(0.3)
    }

    @Test
    fun `text with nothing to read has no vector`() {
        assertThat(vectors.vector("")).isNull()
        assertThat(vectors.vector("   \t\n")).isNull()
        assertThat(vectors.vector("​ ")).isNull()
    }

    @Test
    fun `a vector has unit length and survives packing`() {
        val vector = checkNotNull(vectors.vector("How bridges are built over deep water"))
        assertThat(NeuroTitleVectors.cosine(vector, vector)).isWithin(1e-5).of(1.0)
        val packed = NeuroTitleVectors.pack(vector)
        assertThat(packed.length).isLessThan(180)
        val back = checkNotNull(NeuroTitleVectors.unpack(packed))
        assertThat(NeuroTitleVectors.cosine(back, back)).isWithin(1e-5).of(1.0)
        assertThat(NeuroTitleVectors.cosine(vector, back)).isGreaterThan(0.999)
    }

    @Test
    fun `text that is not a packed vector unpacks to nothing`() {
        assertThat(NeuroTitleVectors.unpack("")).isNull()
        assertThat(NeuroTitleVectors.unpack("not base64 !!")).isNull()
        assertThat(NeuroTitleVectors.unpack("AAAA")).isNull()
        assertThat(NeuroTitleVectors.unpack(NeuroTitleVectors.pack(FloatArray(NeuroTitleVectors.DIMENSIONS)))).isNull()
    }

    @Test
    fun `a missing table yields no vector instead of failing`() {
        assertThat(NeuroTitleVectors { null }.vector("anything at all")).isNull()
        assertThat(NeuroTitleVectors { null }.pieces("anything at all")).isEmpty()
    }

    @Test
    fun `reading a title stays cheap`() {
        val titles =
            golden
                .getValue("cases")
                .jsonArray
                .map {
                    it.jsonObject
                        .getValue("text")
                        .jsonPrimitive.content
                }.filter { it.isNotBlank() }
        val loadStart = System.nanoTime()
        vectors.vector(titles.first())
        val loadMillis = (System.nanoTime() - loadStart) / 1e6
        var sink = 0
        repeat(CALLS) { sink += vectors.vector(titles[it % titles.size]).hashCode() }
        val nanos = LongArray(CALLS)
        for (i in 0 until CALLS) {
            val start = System.nanoTime()
            sink += vectors.vector(titles[i % titles.size]).hashCode()
            nanos[i] = System.nanoTime() - start
        }
        nanos.sort()
        check(sink != Int.MIN_VALUE)
        val median = nanos[CALLS / 2] / 1_000.0
        File("build/reports/neuro-benchmark").apply { mkdirs() }.resolve("title-vector-cost.txt").writeText(
            "title vector: first call with table load %.0f ms, then median %.2f us, p95 %.2f us%n"
                .format(loadMillis, median, nanos[CALLS * 95 / 100] / 1_000.0),
        )
        assertThat(median).isLessThan(100.0)
    }

    private companion object {
        const val CALLS = 20_000
    }
}
