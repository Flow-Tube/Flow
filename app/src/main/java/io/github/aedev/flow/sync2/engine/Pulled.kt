package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync2.changes.IncomingBatch
import io.github.aedev.flow.sync2.data.LinkReadRow
import io.github.aedev.flow.sync2.store.StoreLogin
import io.github.aedev.flow.sync2.store.StreamPosition

/** Batches read from other devices, not applied yet, and how far reading got. */
class Pulled internal constructor(
    val batches: Map<String, List<IncomingBatch>>,
    internal val positions: Map<String, StreamPosition>,
    internal val cursor: Long,
    /** Batches and snapshot manifests read; acks alone don't call for an ack. */
    internal val consumed: Int,
    /** An object is missing or was discarded, so some log was read short of the end. */
    internal val stalled: Boolean,
    internal val acks: Map<String, Map<String, Long>>,
    internal val manifests: List<Logged>,
    internal val links: Set<String?>,
    /** Where reading each link apart from the others stands, and the links that reached where reading of every link stood. */
    internal val reads: List<LinkReadRow>,
    internal val readsDone: List<LinkReadRow>,
    /** The latest store login read, for the caller to keep as pending. */
    val login: StoreLogin?,
    /** Objects removed senders wrote after their logs ended, which [Session.finish] deletes. */
    internal val pastCut: List<String> = emptyList(),
    /** The seq of each sender's object this read had to discard, which stops that sender's log there. */
    val discarded: Map<String, Long> = emptyMap(),
)
