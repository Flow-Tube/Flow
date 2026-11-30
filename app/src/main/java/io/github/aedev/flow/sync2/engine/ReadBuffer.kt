package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync2.changes.IncomingBatch

/** How many bytes of batches a read holds before handing them over: a first sync used to hold the whole library (#2497). */
internal const val HELD_BYTES = 2 * 1024 * 1024

/** Takes batches as a read goes, by sender in the order they were read. */
typealias PullSink = suspend (batches: Map<String, List<IncomingBatch>>) -> Unit

/** Batches read and not handed over yet. */
internal class ReadBuffer(
    private val limit: Int = HELD_BYTES,
) {
    private var held = LinkedHashMap<String, MutableList<IncomingBatch>>()
    private var bytes = 0L

    fun add(
        sender: String,
        batch: IncomingBatch,
    ) {
        held.getOrPut(sender) { ArrayList() } += batch
        bytes += batch.size
    }

    /** The batches held reach the limit, so they go to the apply now. */
    val full: Boolean get() = bytes >= limit

    fun isEmpty(): Boolean = held.isEmpty()

    /** Everything held, which the buffer then lets go of. */
    fun drain(): Map<String, List<IncomingBatch>> =
        held.also {
            held = LinkedHashMap()
            bytes = 0
        }
}
