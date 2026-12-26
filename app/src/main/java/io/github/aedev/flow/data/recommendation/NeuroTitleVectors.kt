/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import android.util.Log
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Base64
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A title as [DIMENSIONS] numbers, so two titles about the same thing land close together whatever
 * words or language they use. Nothing runs but a lookup: the text is cut into the word pieces of a
 * table (distilled offline from multilingual-e5-small, MIT) and the pieces' rows are averaged. The
 * table ships in the app and is read on first use; no title leaves the device.
 */
internal class NeuroTitleVectors(
    private val open: ((String) -> InputStream?)? = null,
) {
    private class Model(
        val rows: HashMap<String, Int>,
        val scores: DoubleArray,
        val table: ByteArray,
        val scales: FloatArray,
        val longestPiece: Int,
        val unknownScore: Double,
    )

    private val model: Model? by lazy { if (open == null) bundled else load(open) }

    /** The unit-length vector of [text], or null when the table holds none of its pieces. */
    fun vector(text: String): FloatArray? {
        val model = model ?: return null
        val rows = segment(model, text)
        if (rows.isEmpty()) return null
        val sums = IntArray(DIMENSIONS)
        for (row in rows) {
            val start = row * BYTES_PER_ROW
            for (i in 0 until BYTES_PER_ROW) {
                val packed = model.table[start + i].toInt() and 0xFF
                sums[2 * i] += (packed ushr 4) - NIBBLE_ZERO
                sums[2 * i + 1] += (packed and 0x0F) - NIBBLE_ZERO
            }
        }
        val vector = FloatArray(DIMENSIONS) { sums[it] * model.scales[it] / rows.size }
        var squares = 0.0
        for (value in vector) squares += value * value
        if (squares == 0.0) return null
        val length = sqrt(squares).toFloat()
        for (i in vector.indices) vector[i] /= length
        return vector
    }

    /** The table's pieces [text] is cut into, in reading order. */
    fun pieces(text: String): List<String> {
        val model = model ?: return emptyList()
        val byRow = arrayOfNulls<String>(model.scores.size)
        model.rows.forEach { (piece, row) -> byRow[row] = piece }
        return segment(model, text).map { byRow[it].orEmpty() }
    }

    /**
     * The most likely cut of [text] into the table's pieces (unigram Viterbi), as table rows. A
     * character no piece covers costs [Model.unknownScore] and yields no row.
     */
    private fun segment(
        model: Model,
        text: String,
    ): List<Int> {
        val points = normalize(text)
        val size = points.size
        if (size == 0) return emptyList()
        val best = DoubleArray(size + 1) { Double.NEGATIVE_INFINITY }
        val back = IntArray(size + 1)
        val row = IntArray(size + 1) { NO_ROW }
        best[0] = 0.0
        for (start in 0 until size) {
            if (best[start] == Double.NEGATIVE_INFINITY) continue
            var singleKnown = false
            val last = minOf(size, start + model.longestPiece)
            for (end in start + 1..last) {
                val found = model.rows[String(points, start, end - start)] ?: continue
                if (end == start + 1) singleKnown = true
                val score = best[start] + model.scores[found]
                if (score > best[end]) {
                    best[end] = score
                    back[end] = start
                    row[end] = found
                }
            }
            if (!singleKnown && best[start] + model.unknownScore > best[start + 1]) {
                best[start + 1] = best[start] + model.unknownScore
                back[start + 1] = start
                row[start + 1] = NO_ROW
            }
        }
        val rows = ArrayList<Int>()
        var end = size
        while (end > 0) {
            if (row[end] != NO_ROW) rows += row[end]
            end = back[end]
        }
        rows.reverse()
        return rows
    }

    companion object {
        /** The table shipped with the app, read once however many readers there are. */
        private val bundled: Model? by lazy { load { NeuroTitleVectors::class.java.getResourceAsStream("/neuro/embedding/$it") } }

        private fun load(open: (String) -> InputStream?): Model? =
            try {
                val started = System.nanoTime()
                val rows = HashMap<String, Int>(PIECE_CAPACITY)
                val scores = ArrayList<Double>(PIECE_CAPACITY)
                var longest = 1
                read(open, "pieces.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val tab = line.lastIndexOf('\t')
                        if (tab <= 0) return@forEach
                        val piece = line.substring(0, tab)
                        rows[piece] = scores.size
                        scores += line.substring(tab + 1).toDouble()
                        longest = maxOf(longest, piece.codePointCount(0, piece.length))
                    }
                }
                val table = read(open, "table.int4").use { it.readBytes() }
                val scaleBytes = ByteBuffer.wrap(read(open, "scales.f32").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
                val scales = FloatArray(DIMENSIONS) { scaleBytes.getFloat(it * Float.SIZE_BYTES) }
                check(table.size == scores.size * BYTES_PER_ROW) { "table holds ${table.size} bytes for ${scores.size} pieces" }
                Log.d(TAG, "Title vector table read in ${(System.nanoTime() - started) / NANOS_PER_MILLI} ms")
                Model(rows, scores.toDoubleArray(), table, scales, longest, scores.min() - UNKNOWN_PENALTY)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to read the title vector table", e)
                null
            }

        private fun read(
            open: (String) -> InputStream?,
            name: String,
        ): InputStream = checkNotNull(open(name)) { "missing $name" }

        private const val TAG = "NeuroTitleVectors"
        private const val NANOS_PER_MILLI = 1_000_000
        const val DIMENSIONS = 128
        private const val BYTES_PER_ROW = DIMENSIONS / 2
        private const val NIBBLE_ZERO = 8
        private const val NO_ROW = -1
        private const val PIECE_CAPACITY = 40_000
        private const val UNKNOWN_PENALTY = 10.0
        private const val WORD_START = 0x2581
        private const val PACK_SCALE = 127f

        /** [text] as the table's pieces expect it: compatibility forms folded, every word led by [WORD_START]. */
        internal fun normalize(text: String): IntArray {
            val folded = Normalizer.normalize(text, Normalizer.Form.NFKC)
            val out = IntArray(folded.length + folded.length / 2 + 1)
            var count = 0
            var wordOpen = false
            var i = 0
            while (i < folded.length) {
                val point = folded.codePointAt(i)
                i += Character.charCount(point)
                if (isGap(point)) {
                    wordOpen = false
                    continue
                }
                if (!wordOpen) {
                    out[count++] = WORD_START
                    wordOpen = true
                }
                out[count++] = point
            }
            return out.copyOf(count)
        }

        private fun isGap(point: Int): Boolean =
            when (Character.getType(point).toByte()) {
                Character.SPACE_SEPARATOR,
                Character.LINE_SEPARATOR,
                Character.PARAGRAPH_SEPARATOR,
                Character.CONTROL,
                Character.FORMAT,
                -> true

                else -> false
            }

        /** How alike two unit-length vectors are, 1 for the same direction. */
        fun cosine(
            a: FloatArray,
            b: FloatArray,
        ): Double {
            var dot = 0.0
            for (i in a.indices) dot += a[i] * b[i]
            return dot
        }

        /** [vector] at one byte per number, as text for a JSON store. */
        fun pack(vector: FloatArray): String =
            Base64.getEncoder().withoutPadding().encodeToString(
                ByteArray(vector.size) { (vector[it] * PACK_SCALE).roundToInt().coerceIn(-127, 127).toByte() },
            )

        /** The unit-length vector [packed] holds, or null when it is not one. */
        fun unpack(packed: String): FloatArray? {
            val bytes = runCatching { Base64.getDecoder().decode(packed) }.getOrNull() ?: return null
            if (bytes.size != DIMENSIONS) return null
            var squares = 0.0
            for (byte in bytes) squares += byte * byte
            if (squares == 0.0) return null
            val length = sqrt(squares).toFloat()
            return FloatArray(DIMENSIONS) { bytes[it] / length }
        }
    }
}
