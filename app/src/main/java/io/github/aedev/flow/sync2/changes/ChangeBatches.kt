package io.github.aedev.flow.sync2.changes

import android.util.Log
import io.github.aedev.flow.sync.apply.ReceivedCollection
import io.github.aedev.flow.sync.protocol.CollectionWire
import io.github.aedev.flow.sync.protocol.RecordPages
import io.github.aedev.flow.sync.protocol.SyncCollection
import io.github.aedev.flow.sync.protocol.SyncSerialization
import io.github.aedev.flow.sync2.crypto.ProtocolError
import io.github.aedev.flow.sync2.crypto.reject
import io.github.aedev.flow.sync2.data.SentDao
import io.github.aedev.flow.sync2.data.SentRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream

private const val TAG = "LinkedSync"

/** FLOW-SYNC/1's chunk size; it keeps every batch well under the 4 MiB object limit. */
private const val RECORDS_PER_BATCH = 1000

/** The brains change with every video watched; spec/protocol.md asks for at most one upload in 6 hours. */
private const val BRAIN_INTERVAL_MS = 6 * 60 * 60 * 1000L

/** The collection of profile names (spec/protocol.md, Profiles); its batches name no link. */
const val PROFILES = "profiles"

internal val BRAINS = setOf(SyncCollection.FLOW_NEURO_BRAIN, SyncCollection.MUSIC_BRAIN)

/** Whether a brain last uploaded at [sentAt] may go out again at [nowMs]. */
internal fun brainUploadDue(
    sentAt: Long?,
    nowMs: Long,
): Boolean = sentAt == null || nowMs - sentAt >= BRAIN_INTERVAL_MS

@Serializable
private class BatchHeader(
    val collection: String,
    val head: String,
    val link: String?,
)

class Batch(
    val collection: String,
    val content: ByteArray,
)

/** A batch read back: its collection, link, the roster head it names, and its records. */
class IncomingBatch(
    val collection: String,
    val link: String?,
    val head: String,
    /** The batch's length in bytes, which counts toward the next snapshot. */
    val size: Int,
    val lines: List<String>,
)

private fun recordKey(
    collection: String,
    record: JsonObject,
): String? {
    fun field(name: String) = record[name]?.jsonPrimitive?.content
    return when (collection) {
        SyncCollection.WATCH_HISTORY -> field("videoId")
        SyncCollection.LIKES -> field("kind")?.let { kind -> field("id")?.let { "$kind:$it" } }
        SyncCollection.PLAYLISTS -> field("syncId")
        SyncCollection.SETTINGS -> field("key")
        SyncCollection.SUBSCRIPTIONS -> field("name")
        SyncCollection.SUBSCRIBED_CHANNELS -> field("channelId")
        SyncCollection.NOTES -> field("id")
        SyncCollection.WATCH_TIME -> field("id")
        PROFILES -> field("link")
        in BRAINS -> ""
        else -> null
    }
}

/** A brain or watch time record carries the time it was exported, which says nothing about its content. */
private fun recordHash(
    collection: String,
    record: JsonObject,
    line: String,
): String =
    if (collection in BRAINS || collection == SyncCollection.WATCH_TIME) {
        SyncSerialization.sha256Hex(SyncSerialization.canonicalJson(JsonObject(record - "hlc")))
    } else {
        SyncSerialization.sha256Hex(line)
    }

/** A header line and then the records, one per line: the format of change batches and snapshot blobs. */
fun batchContent(
    collection: String,
    head: String,
    link: String?,
    lines: List<String>,
): ByteArray {
    val header = SyncSerialization.canonicalJson(Json.encodeToJsonElement(BatchHeader.serializer(), BatchHeader(collection, head, link)))
    val out = ByteArrayOutputStream()
    out.write(header.toByteArray(Charsets.UTF_8))
    for (line in lines) {
        out.write('\n'.code)
        out.write(line.toByteArray(Charsets.UTF_8))
    }
    return out.toByteArray()
}

/**
 * Hands [onBatch] the exported records whose canonical form changed since the last upload, in batches, and returns
 * the hashes to record once every batch reached the store. [head] is this device's roster head, [link] the profile
 * link id, or null for [PROFILES]. Each page is checked against the ledger for its own keys only: loading a
 * collection's whole ledger held one row per history entry (#2836).
 */
suspend fun outgoingBatches(
    sentDao: SentDao,
    exported: Map<String, RecordPages>,
    head: String,
    link: String?,
    nowMs: Long,
    onBatch: suspend (Batch) -> Unit,
): List<SentRecord> {
    val sent = ArrayList<SentRecord>()
    for ((collection, pages) in exported) {
        val changed = ArrayList<String>()
        pages.forEach { page ->
            for (part in page.chunked(SENT_KEYS_PER_QUERY)) {
                val records =
                    part.mapNotNull { line ->
                        val record = Json.parseToJsonElement(line).jsonObject
                        recordKey(collection, record)?.let { key -> Triple(line, key, recordHash(collection, record, line)) }
                    }
                val keys = records.map { it.second }.distinct()
                val previous = sentDao.forKeys(link.orEmpty(), collection, keys).associateBy { it.recordKey }
                for ((line, key, hash) in records) {
                    val last = previous[key]
                    val tooSoon = collection in BRAINS && !brainUploadDue(last?.sentAt, nowMs)
                    if (last?.hash != hash && !tooSoon) {
                        changed += line
                        sent += SentRecord(link.orEmpty(), collection, key, hash, nowMs)
                    }
                }
                while (changed.size >= RECORDS_PER_BATCH) {
                    val batch = changed.subList(0, RECORDS_PER_BATCH)
                    onBatch(Batch(collection, batchContent(collection, head, link, batch)))
                    batch.clear()
                }
            }
        }
        if (changed.isNotEmpty()) onBatch(Batch(collection, batchContent(collection, head, link, changed)))
    }
    return sent
}

/** Records what was uploaded; call only after every batch reached the store. */
suspend fun markSent(
    sentDao: SentDao,
    sent: List<SentRecord>,
) = sentDao.upsert(sent)

/**
 * A batch whose header can't be read is a payload error, which discards its object. A record the merges can't
 * read is left out and the rest still apply, as Flow Desktop does: discarding the object stopped every later
 * change from its sender, for good (#2789).
 */
fun parseBatch(content: ByteArray): IncomingBatch {
    val lines = content.toString(Charsets.UTF_8).split('\n')
    val header =
        try {
            Json.decodeFromString(BatchHeader.serializer(), lines.first())
        } catch (_: IllegalArgumentException) {
            reject(ProtocolError.PAYLOAD)
        }
    val (records, unreadable) = lines.drop(1).filter { it.isNotEmpty() }.partition { readable(header.collection, it) }
    if (unreadable.isNotEmpty()) Log.w(TAG, "Skipped ${unreadable.size} unreadable ${header.collection} records")
    return IncomingBatch(header.collection, header.link, header.head, content.size, records)
}

private fun readable(
    collection: String,
    line: String,
): Boolean =
    try {
        recordKey(collection, Json.parseToJsonElement(line).jsonObject)
        SyncSerialization.checkRecords(collection, listOf(line))
        true
    } catch (_: IllegalArgumentException) {
        false
    }

/**
 * Applies batches of [link] from one sender through the FLOW-SYNC/1 merges, which run in one transaction
 * behind a pre-merge backup. What an applied record looks like in this device's own [export] counts
 * as known to the group, so it isn't sent back: another app's canonical form of the same record
 * differs, and sending that back would bounce between the two forever. A record of this device's
 * that changed since its last upload stays unknown, so it still goes out. [export] is asked for the
 * received records only, by collection and record key: exporting whole collections twice per apply
 * held the library in memory again (#2497).
 */
suspend fun applyBatches(
    sentDao: SentDao,
    link: String,
    batches: List<IncomingBatch>,
    nowMs: Long,
    export: suspend (keys: Map<String, Set<String>>) -> Map<String, CollectionWire>,
    apply: suspend (Map<String, ReceivedCollection>) -> Unit,
) {
    val keys = HashMap<String, MutableSet<String>>()
    val received =
        batches.groupBy { it.collection }.mapValues { (collection, parts) ->
            val lines = parts.flatMap { it.lines }
            for (line in lines) {
                recordKey(collection, Json.parseToJsonElement(line).jsonObject)?.let { keys.getOrPut(collection) { HashSet() } += it }
            }
            ReceivedCollection(lines)
        }
    val before = ownHashes(export(keys), keys)
    apply(received)
    val after = ownHashes(export(keys), keys)
    val known = ArrayList<SentRecord>()
    for ((collection, hashes) in after) {
        val previous =
            hashes.keys
                .chunked(SENT_KEYS_PER_QUERY)
                .flatMap { sentDao.forKeys(link, collection, it) }
                .associateBy { it.recordKey }
        for ((key, hash) in hashes) {
            val last = previous[key]?.hash
            val pending = before[collection]?.get(key).let { it != null && it != last }
            if (!pending && hash != last) known += SentRecord(link, collection, key, hash, nowMs)
        }
    }
    sentDao.upsert(known)
}

/** The hash of each of [keys] in this device's own export, by collection and record key. */
private fun ownHashes(
    exported: Map<String, CollectionWire>,
    keys: Map<String, Set<String>>,
): Map<String, Map<String, String>> =
    exported.mapValues { (collection, wire) ->
        val wanted = keys[collection].orEmpty()
        wire.lines
            .mapNotNull { line ->
                val record = Json.parseToJsonElement(line).jsonObject
                recordKey(collection, record)?.takeIf { it in wanted }?.let { it to recordHash(collection, record, line) }
            }.toMap()
    }

/** Record keys per IN query, under SQLite's 999-variable limit on older Android. */
private const val SENT_KEYS_PER_QUERY = 500
