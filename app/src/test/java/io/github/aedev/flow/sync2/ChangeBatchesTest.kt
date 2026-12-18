package io.github.aedev.flow.sync2

import io.github.aedev.flow.sync.apply.ReceivedCollection
import io.github.aedev.flow.sync.protocol.CollectionWire
import io.github.aedev.flow.sync.protocol.RecordPages
import io.github.aedev.flow.sync.protocol.SyncCollection
import io.github.aedev.flow.sync.protocol.SyncSerialization
import io.github.aedev.flow.sync.protocol.asPages
import io.github.aedev.flow.sync2.changes.Batch
import io.github.aedev.flow.sync2.changes.applyBatches
import io.github.aedev.flow.sync2.changes.markSent
import io.github.aedev.flow.sync2.changes.outgoingBatches
import io.github.aedev.flow.sync2.changes.parseBatch
import io.github.aedev.flow.sync2.crypto.ProtocolError
import io.github.aedev.flow.sync2.crypto.ProtocolException
import io.github.aedev.flow.sync2.data.LastSent
import io.github.aedev.flow.sync2.data.SentDao
import io.github.aedev.flow.sync2.data.SentRecord
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ChangeBatchesTest {
    private class MemorySent : SentDao {
        val records = HashMap<Triple<String, String, String>, SentRecord>()
        val keysAsked = ArrayList<Int>()
        var wholeCollectionReads = 0

        override suspend fun forCollection(
            link: String,
            collection: String,
        ) = records.values.filter { it.link == link && it.collection == collection }.also { wholeCollectionReads++ }

        override suspend fun forKeys(
            link: String,
            collection: String,
            keys: List<String>,
        ): List<SentRecord> {
            keysAsked += keys.size
            return records.values.filter { it.link == link && it.collection == collection && it.recordKey in keys }
        }

        override suspend fun lastSent(link: String) =
            records.values
                .filter { it.link == link }
                .groupBy { it.collection }
                .map { (collection, sent) -> LastSent(collection, sent.maxOf { it.sentAt }) }

        override suspend fun upsert(records: List<SentRecord>) {
            records.forEach { this.records[Triple(it.link, it.collection, it.recordKey)] = it }
        }
    }

    private val head = "ab".repeat(32)

    private fun wire(vararg lines: String) = CollectionWire(lines.toList(), lines.size, "")

    private fun history(vararg titles: Pair<String, String>) =
        mapOf(SyncCollection.WATCH_HISTORY to wire(*titles.map { (id, title) -> """{"title":"$title","videoId":"$id"}""" }.toTypedArray()))

    private class Upload(
        val batches: List<Batch>,
        val sent: List<SentRecord>,
    )

    private suspend fun outgoing(
        sentDao: SentDao,
        exported: Map<String, RecordPages>,
        link: String = "link-a",
        nowMs: Long = 0,
    ): Upload {
        val batches = ArrayList<Batch>()
        val sent = outgoingBatches(sentDao, exported, head, link, nowMs) { batches += it }
        return Upload(batches, sent)
    }

    private suspend fun sentLines(
        sent: MemorySent,
        exported: Map<String, CollectionWire>,
        nowMs: Long = 0,
    ): List<String> {
        val outgoing = outgoing(sent, exported.asPages(), nowMs = nowMs)
        markSent(sent, outgoing.sent)
        return outgoing.batches.flatMap { parseBatch(it.content).lines }
    }

    @Test
    fun only_records_that_changed_since_the_last_upload_go_out() =
        runTest {
            val sent = MemorySent()
            assertEquals(2, sentLines(sent, history("a" to "one", "b" to "two")).size)
            assertEquals(0, sentLines(sent, history("a" to "one", "b" to "two")).size)
            assertEquals(listOf("""{"title":"renamed","videoId":"b"}"""), sentLines(sent, history("a" to "one", "b" to "renamed")))
        }

    @Test
    fun a_batch_names_its_collection_head_and_link() =
        runTest {
            val batch = outgoing(MemorySent(), history("a" to "one").asPages()).batches.single()
            val parsed = parseBatch(batch.content)
            assertEquals(SyncCollection.WATCH_HISTORY, parsed.collection)
            assertEquals(head, parsed.head)
            assertEquals("link-a", parsed.link)
            assertEquals(batch.content.size, parsed.size)
        }

    @Test
    fun a_record_the_merges_can_t_read_is_left_out_and_the_rest_are_kept() {
        val good = listOf("""{"title":"one","videoId":"a"}""", """{"title":"two","videoId":"b"}""")
        val content =
            listOf(
                """{"collection":"${SyncCollection.WATCH_HISTORY}","head":"$head","link":"link-a"}""",
                good[0],
                """{"title":"bad","videoId":{"not":"a string"}}""",
                """{"title":"bad","videoId":"c","progress":"half"}""",
                "not json",
                good[1],
            ).joinToString("\n")
        val parsed = parseBatch(content.toByteArray())
        assertEquals(good, parsed.lines)
        assertEquals(content.toByteArray().size, parsed.size)
    }

    @Test
    fun a_batch_without_a_header_is_refused_as_a_payload() {
        for (content in listOf(
            "",
            "not json",
            """{"collection":"likes","head":""}""",
            """{"collection":"likes","head":"","link":null,"v":3}""",
            "[]",
        )) {
            val error = runCatching { parseBatch(content.toByteArray()) }.exceptionOrNull()
            assertEquals(content, ProtocolError.PAYLOAD, (error as? ProtocolException)?.error)
        }
    }

    @Test
    fun large_collections_are_split_into_batches_of_a_thousand() =
        runTest {
            val exported = history(*(1..2500).map { "v$it" to "t" }.toTypedArray())
            val batches = outgoing(MemorySent(), exported.asPages()).batches
            assertEquals(listOf(1000, 1000, 500), batches.map { parseBatch(it.content).lines.size })
        }

    @Test
    fun records_handed_over_in_pages_go_out_in_the_same_batches_as_all_at_once() =
        runTest {
            val lines = (1..2500).map { """{"title":"t","videoId":"v$it"}""" }
            val whole = outgoing(MemorySent(), mapOf(SyncCollection.WATCH_HISTORY to wire(*lines.toTypedArray()).asPages()))
            val paged =
                outgoing(
                    MemorySent(),
                    mapOf(SyncCollection.WATCH_HISTORY to RecordPages { onPage -> lines.chunked(700).forEach { onPage(it) } }),
                )

            assertEquals(whole.batches.map { parseBatch(it.content).lines }, paged.batches.map { parseBatch(it.content).lines })
            assertEquals(whole.sent.map { it.recordKey to it.hash }, paged.sent.map { it.recordKey to it.hash })
        }

    @Test
    fun the_ledger_is_read_for_each_page_s_own_keys_only() =
        runTest {
            val sent = MemorySent()
            val exported = history(*(1..1200).map { "v$it" to "t" }.toTypedArray())
            markSent(sent, outgoing(sent, exported.asPages()).sent)
            sent.keysAsked.clear()

            assertEquals(0, outgoing(sent, exported.asPages()).batches.size)
            assertEquals(0, sent.wholeCollectionReads)
            assertEquals(1200, sent.keysAsked.sum())
            assertEquals(true, sent.keysAsked.all { it <= 500 })
        }

    @Test
    fun brains_go_out_at_most_every_six_hours_and_ignore_their_export_time() =
        runTest {
            val sent = MemorySent()
            val brain = { hlc: String, weight: Int -> mapOf(SyncCollection.FLOW_NEURO_BRAIN to wire("""{"hlc":"$hlc","w":$weight}""")) }
            val hour = 60 * 60 * 1000L
            assertEquals(1, sentLines(sent, brain("1", 1), nowMs = 0).size)
            assertEquals(0, sentLines(sent, brain("2", 1), nowMs = 7 * hour).size)
            assertEquals(0, sentLines(sent, brain("3", 2), nowMs = 2 * hour).size)
            assertEquals(1, sentLines(sent, brain("4", 2), nowMs = 7 * hour).size)
        }

    @Test
    fun applied_records_are_merged_once_and_not_sent_back() =
        runTest {
            val sent = MemorySent()
            val remote = outgoing(MemorySent(), history(*(1..1200).map { "v$it" to "t" }.toTypedArray()).asPages())
            var applied: Map<String, ReceivedCollection> = emptyMap()
            val ids = (1..1200).map { "v$it" to "t" }.toTypedArray()
            applyBatches(
                sent,
                "link-a",
                remote.batches.map { parseBatch(it.content) },
                0,
                { if (applied.isEmpty()) emptyMap() else history(*ids) },
            ) {
                applied =
                    it
            }
            assertEquals(1200, applied.getValue(SyncCollection.WATCH_HISTORY).lines.size)
            assertEquals(0, sentLines(sent, history(*(1..1200).map { "v$it" to "t" }.toTypedArray())).size)
        }

    @Test
    fun applying_exports_only_the_received_records_once_before_and_once_after_the_merge() =
        runTest {
            val remote = outgoing(MemorySent(), history("a" to "one").asPages())
            val exports = ArrayList<Map<String, Set<String>>>()
            var received: ReceivedCollection? = null
            applyBatches(
                MemorySent(),
                "link-a",
                remote.batches.map { parseBatch(it.content) },
                0,
                {
                    exports += it
                    history("a" to "one")
                },
            ) { received = it.getValue(SyncCollection.WATCH_HISTORY) }
            val asked = mapOf(SyncCollection.WATCH_HISTORY to setOf("a"))
            assertEquals(listOf(asked, asked), exports)
            val lines = checkNotNull(received).lines
            assertEquals(SyncSerialization.sha256Hex(lines.joinToString("\n")), checkNotNull(received).hash)
        }

    @Test
    fun a_few_records_into_a_large_library_never_ask_for_a_whole_collection() =
        runTest {
            val incoming =
                history("v7" to "seven", "v99" to "ninety-nine") +
                    mapOf(SyncCollection.LIKES to wire("""{"id":"v7","kind":"video","state":"liked"}"""))
            val remote = outgoing(MemorySent(), incoming.asPages())
            val library = (1..5_000).map { "v$it" to "t" }.toTypedArray()
            val exports = ArrayList<Map<String, Set<String>>>()
            applyBatches(
                MemorySent(),
                "link-a",
                remote.batches.map { parseBatch(it.content) },
                0,
                { keys ->
                    exports += keys
                    history(*library).mapValues { (_, wire) ->
                        wire(
                            *wire.lines
                                .filter { line ->
                                    keys.getValue(SyncCollection.WATCH_HISTORY).any {
                                        "\"$it\"" in
                                            line
                                    }
                                }.toTypedArray(),
                        )
                    }
                },
            ) {}
            val asked = mapOf(SyncCollection.WATCH_HISTORY to setOf("v7", "v99"), SyncCollection.LIKES to setOf("video:v7"))
            assertEquals(listOf(asked, asked), exports)
        }

    /** One device's watch history, exported in its own canonical form: Desktop orders the fields differently. */
    private inner class Device(
        val titleFirst: Boolean,
    ) {
        val titles = LinkedHashMap<String, String>()
        val sent = MemorySent()

        fun export() =
            mapOf(
                SyncCollection.WATCH_HISTORY to
                    wire(
                        *titles
                            .map { (id, title) ->
                                if (titleFirst) """{"title":"$title","videoId":"$id"}""" else """{"videoId":"$id","title":"$title"}"""
                            }.toTypedArray(),
                    ),
            )

        suspend fun push(): List<Batch> = outgoing(sent, export().asPages(), "link").also { markSent(sent, it.sent) }.batches

        /** Takes every received title, except for [keep], whose local edit is newer. */
        suspend fun receive(
            batches: List<Batch>,
            keep: Set<String> = emptySet(),
        ) = applyBatches(sent, "link", batches.map { parseBatch(it.content) }, 0, { export() }) { received ->
            for (line in received[SyncCollection.WATCH_HISTORY]?.lines.orEmpty()) {
                val record = Json.parseToJsonElement(line).jsonObject
                val id = record.getValue("videoId").jsonPrimitive.content
                if (id !in keep) titles[id] = record.getValue("title").jsonPrimitive.content
            }
        }
    }

    @Test
    fun devices_whose_canonical_forms_differ_exchange_once_and_then_stay_quiet() =
        runTest {
            val phone = Device(titleFirst = true).apply { titles["v1"] = "one" }
            val desktop = Device(titleFirst = false).apply { titles["v2"] = "two" }
            phone.receive(desktop.push())
            desktop.receive(phone.push())
            repeat(2) {
                assertEquals(emptyList<Batch>(), phone.push())
                assertEquals(emptyList<Batch>(), desktop.push())
            }
            assertEquals(mapOf("v1" to "one", "v2" to "two"), phone.titles)
            assertEquals(phone.titles, desktop.titles)
        }

    @Test
    fun a_local_edit_not_uploaded_yet_still_goes_out_after_a_merge() =
        runTest {
            val phone = Device(titleFirst = true).apply { titles["v1"] = "old" }
            val desktop = Device(titleFirst = false).apply { titles["v1"] = "theirs" }
            phone.push()
            phone.titles["v1"] = "mine"
            phone.receive(desktop.push(), keep = setOf("v1"))
            assertEquals(listOf("""{"title":"mine","videoId":"v1"}"""), phone.push().flatMap { parseBatch(it.content).lines })
        }

    @Test
    fun a_day_of_watch_time_goes_out_again_only_when_its_time_changes() =
        runTest {
            fun day(
                videoMs: Long,
                hlc: String,
            ) = mapOf(
                SyncCollection.WATCH_TIME to
                    wire(
                        """{"date":"2026-12-14","device":"Pixel","hlc":"$hlc","id":"l:2026-12-14","ledger":"l","musicMs":0,"videoMs":$videoMs}""",
                    ),
            )
            val sent = MemorySent()

            assertEquals(1, sentLines(sent, day(1_000, "a")).size)
            assertEquals(0, sentLines(sent, day(1_000, "b")).size)
            assertEquals(1, sentLines(sent, day(2_000, "c")).size)
        }
}
