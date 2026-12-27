package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync.protocol.CollectionWire
import io.github.aedev.flow.sync.protocol.RecordPages
import io.github.aedev.flow.sync.protocol.asPages
import io.github.aedev.flow.sync2.changes.markSent
import io.github.aedev.flow.sync2.changes.outgoingBatches
import io.github.aedev.flow.sync2.store.ObjectType

/**
 * Uploads what changed locally in [link] (null for `profiles`) since the last upload; returns how many batches
 * went out. Each batch is written as soon as it is full, so a first upload of a large library holds one batch.
 */
suspend fun Session.push(
    exported: Map<String, RecordPages>,
    link: String?,
): Int {
    if (state.recoveryDue) return 0
    var written = 0
    val sent =
        outgoingBatches(db.sent(), exported, state.head, link, System.currentTimeMillis()) { batch ->
            write(ObjectType.CHANGES, batch.content)
            written++
        }
    markSent(db.sent(), sent)
    return written
}

@JvmName("pushWires")
suspend fun Session.push(
    exported: Map<String, CollectionWire>,
    link: String?,
): Int = push(exported.asPages(), link)
