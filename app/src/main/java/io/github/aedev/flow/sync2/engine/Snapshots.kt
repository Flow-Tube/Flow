package io.github.aedev.flow.sync2.engine

import io.github.aedev.flow.sync.crypto.SyncBytes
import io.github.aedev.flow.sync.protocol.CollectionWire
import io.github.aedev.flow.sync.protocol.RecordPages
import io.github.aedev.flow.sync.protocol.SyncSerialization
import io.github.aedev.flow.sync.protocol.asPages
import io.github.aedev.flow.sync2.changes.batchContent
import io.github.aedev.flow.sync2.crypto.ProtocolError
import io.github.aedev.flow.sync2.crypto.encodePayload
import io.github.aedev.flow.sync2.crypto.purposeKey
import io.github.aedev.flow.sync2.crypto.reject
import io.github.aedev.flow.sync2.crypto.sealBlob
import io.github.aedev.flow.sync2.crypto.sha256
import io.github.aedev.flow.sync2.data.SnapshotDao
import io.github.aedev.flow.sync2.store.ObjectType
import io.github.aedev.flow.sync2.store.StorePaths
import io.github.aedev.flow.sync2.store.checkSeq
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val MERGED_LIMIT = 1024 * 1024L
private const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L

/** spec/store.md asks for at most 2 MiB of payload per blob. */
private const val BLOB_CONTENT_LIMIT = 2 * 1024 * 1024

@Serializable
data class Part(
    val blob: String,
    val collection: String,
    val size: Long,
)

/** The last object of a log that a snapshot includes, so reading can go on from it. */
@Serializable
data class Tip(
    val hash: String,
    val seq: Long,
)

@Serializable
data class Manifest(
    val head: String,
    val link: String?,
    val parts: List<Part>,
    val vv: Map<String, Tip>,
)

internal fun parseManifest(content: ByteArray): Manifest {
    val manifest =
        try {
            Json.decodeFromString(Manifest.serializer(), content.toString(Charsets.UTF_8))
        } catch (_: SerializationException) {
            reject(ProtocolError.PAYLOAD)
        }
    manifest.vv.values.forEach { checkSeq(it.seq) }
    return manifest
}

suspend fun SnapshotDao.isDue(
    link: String,
    nowMs: Long,
): Boolean = forLink(link)?.let { it.mergedBytes > MERGED_LIMIT || nowMs - it.writtenMs >= MAX_AGE_MS } ?: false

/** Gathers records into blob-sized groups as they arrive, handing each full group to [onChunk]. */
internal class BlobChunks(
    private val onChunk: suspend (List<String>) -> Unit,
) {
    private var chunk: MutableList<String>? = null
    private var size = 0

    suspend fun add(line: String) {
        val bytes = line.toByteArray().size
        val current = chunk
        if (current == null || size + bytes >= BLOB_CONTENT_LIMIT) {
            current?.let { onChunk(it) }
            chunk = ArrayList()
            size = 0
        }
        checkNotNull(chunk) += line
        size += bytes + 1
    }

    suspend fun finish() {
        chunk?.let { onChunk(it) }
        chunk = null
    }
}

/**
 * Writes [exported], the whole state of [link] (null for `profiles`), as blobs and then a manifest naming the last
 * object of every log merged into it. Of the profiles' links only the active one qualifies, once nothing kept for it
 * is left to apply. Collections are read one at a time and their records sealed a blob at a time (#2836).
 */
suspend fun Session.writeSnapshot(
    exported: Map<String, RecordPages>,
    link: String?,
) {
    if (state.recoveryDue) return
    val epoch = state.epoch
    val key = purposeKey(sealingKey(), group, epoch, ObjectType.SNAPSHOT.purpose)
    val parts = ArrayList<Part>()
    for ((collection, pages) in exported) {
        val blobs =
            BlobChunks { lines ->
                val blob = sealBlob(key, group, epoch, device.did, encodePayload(batchContent(collection, state.head, link, lines)))
                val name = SyncBytes.toHex(sha256(blob))
                store.putObject(StorePaths.blob(me, name), blob)
                parts += Part(name, collection, blob.size.toLong())
            }
        pages.forEach { page -> page.forEach { blobs.add(it) } }
        blobs.finish()
    }
    val vv = db.groups().streams().associate { it.did to Tip(it.hash, it.seq) } + (me to Tip(record.ownPrev, record.ownSeq))
    val manifest = Manifest(state.head, link, parts, vv.toSortedMap())
    write(ObjectType.SNAPSHOT, SyncSerialization.canonicalJson(Json.encodeToJsonElement(Manifest.serializer(), manifest)).toByteArray())
    recordManifests(listOf(Logged(me, record.ownSeq, manifest)))
    db.snapshots().written(link.orEmpty(), System.currentTimeMillis())
}

@JvmName("writeSnapshotWires")
suspend fun Session.writeSnapshot(
    exported: Map<String, CollectionWire>,
    link: String?,
) = writeSnapshot(exported.asPages(), link)
