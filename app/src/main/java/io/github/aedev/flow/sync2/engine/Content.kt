package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync2.changes.IncomingBatch
import io.github.aedev.flow.sync2.store.StoreLogin

/** What a log object carries, once checked and opened. */
internal sealed interface Content {
    class Batch(
        val batch: IncomingBatch,
    ) : Content

    class Snapshot(
        val manifest: Manifest,
    ) : Content

    class Ack(
        val vv: Map<String, Long>,
    ) : Content

    /** A store login this device may take; null when the read rule says to ignore it. */
    class Login(
        val login: StoreLogin?,
    ) : Content
}
