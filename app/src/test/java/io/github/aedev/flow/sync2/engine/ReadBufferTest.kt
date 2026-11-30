package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync2.changes.IncomingBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadBufferTest {
    private fun batch(
        size: Int,
        id: Int = 0,
    ) = IncomingBatch("watch_history", "link", "head", size, listOf("""{"videoId":"v$id"}"""))

    /** Reads 500 batches the way a pull does, handing over whenever the buffer is full. */
    private fun handOvers(
        limit: Int,
        size: Int,
    ): List<Map<String, List<IncomingBatch>>> {
        val buffer = ReadBuffer(limit)
        val out = ArrayList<Map<String, List<IncomingBatch>>>()
        repeat(500) {
            buffer.add("sender-${it % 3}", batch(size, it))
            if (buffer.full) out += buffer.drain()
        }
        if (!buffer.isEmpty()) out += buffer.drain()
        return out
    }

    @Test
    fun a_limit_of_one_batch_hands_over_each_batch_on_its_own() {
        val out = handOvers(limit = 1_000, size = 1_000)
        assertEquals(500, out.size)
        assertEquals(1, out.maxOf { held -> held.values.sumOf { it.size } })
    }

    @Test
    fun nothing_held_ever_passes_the_limit_by_more_than_one_batch() {
        val out = handOvers(limit = 10_000, size = 3_000)
        assertTrue(out.all { held -> held.values.sumOf { batches -> batches.sumOf { it.size } } < 10_000 + 3_000 })
        assertEquals(500, out.sumOf { held -> held.values.sumOf { it.size } })
    }

    @Test
    fun each_sender_keeps_its_batches_in_the_order_they_were_read() {
        val bySender = HashMap<String, MutableList<Int>>()
        for (held in handOvers(limit = 4_000, size = 1_000)) {
            held.forEach { (sender, batches) ->
                bySender.getOrPut(sender) { ArrayList() } +=
                    batches.map {
                        it.lines
                            .single()
                            .filter(Char::isDigit)
                            .toInt()
                    }
            }
        }
        assertEquals(500, bySender.values.sumOf { it.size })
        bySender.forEach { (sender, ids) -> assertEquals(sender, ids.sorted(), ids) }
        assertEquals((0 until 500 step 3).toList(), bySender.getValue("sender-0"))
    }

    @Test
    fun a_drained_buffer_starts_empty() {
        val buffer = ReadBuffer(limit = 10)
        buffer.add("a", batch(20))
        assertTrue(buffer.full)
        buffer.drain()
        assertTrue(buffer.isEmpty())
        assertFalse(buffer.full)
    }
}
