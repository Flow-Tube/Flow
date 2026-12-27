package io.github.aedev.flow.sync.protocol

/**
 * A collection's records as JSON lines, handed over a page at a time and only when asked for, so an
 * upload or snapshot holds one page of a large collection and one collection at a time (#2836).
 */
fun interface RecordPages {
    suspend fun forEach(onPage: suspend (List<String>) -> Unit)
}

fun CollectionWire.asPages(): RecordPages = RecordPages { onPage -> onPage(lines) }

fun Map<String, CollectionWire>.asPages(): Map<String, RecordPages> = mapValues { (_, wire) -> wire.asPages() }
