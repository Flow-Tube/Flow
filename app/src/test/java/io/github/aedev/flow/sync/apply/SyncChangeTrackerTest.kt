package io.github.aedev.flow.sync.apply

import io.github.aedev.flow.sync.canonical.CanonicalLike
import io.github.aedev.flow.sync.canonical.CanonicalPlaylist
import io.github.aedev.flow.sync.canonical.CanonicalPlaylistItem
import io.github.aedev.flow.sync.canonical.CanonicalSetting
import io.github.aedev.flow.sync.canonical.CanonicalSubscriptionGroup
import io.github.aedev.flow.sync.canonical.CanonicalWatchHistory
import io.github.aedev.flow.sync.identity.DeviceIdentity
import io.github.aedev.flow.sync.identity.Hlc
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncChangeTrackerTest {
    private val node = "phone123"
    private val ledgers = HashMap<String, CollectionLedger>()
    private val data: SyncDataAccess = mockk()
    private val store: SyncChangeLedgerStore =
        mockk {
            val name = slot<String>()
            val transform = slot<(CollectionLedger) -> CollectionLedger>()
            coEvery { update(capture(name), capture(transform)) } answers {
                transform.captured(ledgers[name.captured] ?: CollectionLedger()).also { ledgers[name.captured] = it }
            }
            coEvery { load(capture(name)) } answers { ledgers[name.captured] ?: CollectionLedger() }
        }
    private var clock = 0L
    private val identity: DeviceIdentity =
        mockk {
            coEvery { editTime() } answers { maxOf(System.currentTimeMillis(), clock + 1) }
            val seen = slot<Long>()
            coEvery { observe(capture(seen)) } answers { clock = maxOf(clock, seen.captured) }
        }
    private val tracker = SyncChangeTracker(data, store, identity)

    private fun history(vararg ids: String) =
        ids.map { CanonicalWatchHistory(videoId = it, watchedAtMs = 10, hlc = Hlc(10, 0, node).encode()) }

    /** Serves [records] the way [SyncDataAccess] pages the table: in id order, after an id, up to a limit. */
    private fun givenHistory(records: List<CanonicalWatchHistory>) {
        val sorted = records.sortedBy { it.videoId }
        coEvery { data.readWatchHistoryPage(node, any(), any()) } answers {
            sorted.filter { it.videoId > secondArg<String>() }.take(thirdArg())
        }
        coEvery { data.readWatchHistoryKeys(any(), any()) } answers {
            sorted.map { it.videoId }.filter { it > firstArg<String>() }.take(secondArg())
        }
    }

    @Test
    fun a_history_entry_deleted_here_goes_out_as_a_tombstone() =
        runBlocking {
            givenHistory(history("a", "b"))
            tracker.watchHistory(node)
            givenHistory(history("a"))

            val out = tracker.watchHistory(node)

            val tombstone = out.single { it.videoId == "b" }
            assertTrue(tombstone.deleted)
            assertTrue("stamped when the deletion was seen, after the watch", Hlc.decode(tombstone.hlc).physicalMs > 10)
        }

    @Test
    fun a_received_part_reads_and_diffs_only_its_own_history() =
        runBlocking {
            givenHistory(history("a", "b", "c"))
            tracker.watchHistory(node)
            coEvery { data.readWatchHistoryOf(node, setOf("b", "c", "z")) } returns history("c")

            val out = tracker.watchHistoryOf(node, setOf("b", "c", "z"))

            assertEquals(setOf("b", "c"), out.map { it.videoId }.toSet())
            assertTrue(out.single { it.videoId == "b" }.deleted)
            coVerify(exactly = 1) { data.readWatchHistoryPage(node, "", any()) }
            coVerify(exactly = 0) { data.readWatchHistoryKeys(any(), any()) }
            assertTrue(
                "a is untouched",
                ledgers
                    .getValue(SyncChangeLedgerStore.WATCH_HISTORY)
                    .entries
                    .getValue("a")
                    .let { !it.deleted },
            )
        }

    @Test
    fun settling_a_part_keeps_the_rest_of_the_ledger() =
        runBlocking {
            givenHistory(history("a", "b"))
            tracker.watchHistory(node)

            tracker.settleWatchHistoryOf(setOf("n"), history("n"))

            assertEquals(setOf("a", "b", "n"), ledgers.getValue(SyncChangeLedgerStore.WATCH_HISTORY).entries.keys)
        }

    @Test
    fun the_first_part_sets_the_ledger_up_from_the_ids_alone() =
        runBlocking {
            givenHistory(history("a", "b"))
            coEvery { data.readWatchHistoryOf(node, setOf("b")) } returns history("b")

            val out = tracker.watchHistoryOf(node, setOf("b"))

            assertEquals(listOf("b"), out.map { it.videoId })
            assertEquals(setOf("a", "b"), ledgers.getValue(SyncChangeLedgerStore.WATCH_HISTORY).entries.keys)
            coVerify(exactly = 0) { data.readWatchHistoryPage(any(), any(), any()) }
        }

    @Test
    fun a_long_history_goes_out_a_page_at_a_time_with_the_tombstones_last() =
        runBlocking {
            val ids = (1000..2200).map { "v$it" }
            givenHistory(history(*ids.toTypedArray()))
            tracker.watchHistory(node)
            givenHistory(history(*(ids - "v1500").toTypedArray()))

            val pages = ArrayList<List<CanonicalWatchHistory>>()
            tracker.watchHistoryPages(node) { pages += it }

            assertEquals(listOf(500, 500, 200, 1), pages.map { it.size })
            assertEquals(ids - "v1500", pages.dropLast(1).flatten().map { it.videoId })
            assertTrue(pages.last().single().let { it.videoId == "v1500" && it.deleted })
            assertEquals(pages.flatten(), tracker.watchHistory(node))
        }

    @Test
    fun an_unlike_goes_out_as_state_none() =
        runBlocking {
            val like = CanonicalLike(kind = "video", id = "v1", state = CanonicalLike.STATE_LIKED, updatedAtMs = 5)
            coEvery { data.readLikes(node) } returns listOf(like)
            tracker.likes(node)
            coEvery { data.readLikes(node) } returns emptyList()

            val tombstone = tracker.likes(node).single()

            assertEquals("v1", tombstone.id)
            assertEquals("video", tombstone.kind)
            assertEquals(CanonicalLike.STATE_NONE, tombstone.state)
        }

    @Test
    fun a_desktop_tombstone_is_relayed_on_the_next_export() =
        runBlocking {
            givenHistory(history("a"))
            tracker.watchHistory(node)
            val desktopTombstone =
                CanonicalWatchHistory(videoId = "a", hlc = Hlc(System.currentTimeMillis(), 0, "deskuuid").encode(), deleted = true)
            tracker.settleWatchHistory(listOf(desktopTombstone))
            givenHistory(emptyList())

            assertEquals(listOf(desktopTombstone), tracker.watchHistory(node))
        }

    @Test
    fun an_untouched_group_keeps_its_stamp_and_an_edited_one_is_restamped() =
        runBlocking {
            val tech = CanonicalSubscriptionGroup(name = "Tech", channelIds = listOf("UCa"))
            val news = CanonicalSubscriptionGroup(name = "News", channelIds = listOf("UCb"))
            coEvery { data.readSubscriptions("") } returns listOf(tech, news)
            tracker.groups(node)
            coEvery { data.readSubscriptions("") } returns listOf(tech, news.copy(channelIds = listOf("UCb", "UCc")))

            val out = tracker.groups(node).associateBy { it.name }

            assertEquals("never edited since tracking began", 0L, Hlc.decode(out.getValue("Tech").hlc).physicalMs)
            assertTrue(Hlc.decode(out.getValue("News").hlc).physicalMs > 0)
        }

    @Test
    fun a_track_removed_from_a_playlist_goes_out_as_an_item_tombstone() =
        runBlocking {
            fun gym(vararg ids: String) =
                CanonicalPlaylist(
                    syncId = "p1",
                    title = "Gym",
                    items = ids.mapIndexed { i, id -> CanonicalPlaylistItem(videoId = id, position = i.toLong()) },
                )
            coEvery { data.readPlaylists("") } returns listOf(gym("v1", "v2"))
            tracker.playlists(node)
            coEvery { data.readPlaylists("") } returns listOf(gym("v1"))

            val items = tracker.playlists(node).single().items

            assertEquals(listOf("v1", "v2"), items.map { it.videoId })
            assertTrue(items.single { it.videoId == "v2" }.deleted)
        }

    @Test
    fun a_deleted_playlist_goes_out_as_a_tombstone_built_from_its_last_known_shape() =
        runBlocking {
            val saved = CanonicalPlaylist(syncId = "yt:PL1", origin = CanonicalPlaylist.ORIGIN_YOUTUBE, youtubeId = "PL1", title = "Mix")
            coEvery { data.readPlaylists("") } returns listOf(saved)
            tracker.playlists(node)
            coEvery { data.readPlaylists("") } returns emptyList()

            val tombstone = tracker.playlists(node).single()

            assertTrue(tombstone.deleted)
            assertEquals("PL1", tombstone.youtubeId)
            assertEquals(CanonicalPlaylist.ORIGIN_YOUTUBE, tombstone.origin)
        }

    @Test
    fun desktop_only_settings_pass_through_unchanged() =
        runBlocking {
            val desktopOnly = CanonicalSetting("desktop.subtitle_font_size", JsonPrimitive(18), "700:0:deskuuid")
            val autoplay = CanonicalSetting("autoplay", JsonPrimitive(true), "")
            coEvery { data.readSettings("") } returns listOf(autoplay)
            tracker.settings(node)
            tracker.settleSettings(listOf(autoplay.copy(hlc = Hlc(0, 0, node).encode()), desktopOnly))

            val out = tracker.settings(node)

            assertEquals(desktopOnly, out.single { it.key == desktopOnly.key })
            assertEquals(0L, Hlc.decode(out.single { it.key == "autoplay" }.hlc).physicalMs)
        }

    @Test
    fun an_edit_after_a_newer_peer_stamp_is_stamped_after_it() =
        runBlocking {
            val later = System.currentTimeMillis() + 3_600_000
            val group = CanonicalSubscriptionGroup(name = "Music", channelIds = listOf("c1"), hlc = Hlc(later, 0, "deskuuid").encode())
            coEvery { data.readSubscriptions("") } returns listOf(group.copy(hlc = ""))
            tracker.settleGroups(listOf(group))
            coEvery { data.readSubscriptions("") } returns listOf(group.copy(channelIds = listOf("c1", "c2"), hlc = ""))

            val edited = tracker.groups(node).single()

            assertTrue("a clock an hour behind still stamps after the peer", Hlc.decode(edited.hlc).physicalMs > later)
        }

    @Test
    fun a_channel_removed_from_a_group_goes_out_as_a_member_tombstone() =
        runBlocking {
            coEvery { data.readSubscriptions("") } returns
                listOf(CanonicalSubscriptionGroup(name = "Tech", channelIds = listOf("c1", "c2")))
            tracker.groups(node)
            coEvery { data.readSubscriptions("") } returns listOf(CanonicalSubscriptionGroup(name = "Tech", channelIds = listOf("c1")))

            val group = tracker.groups(node).single()

            assertEquals(listOf("c1"), group.channelIds)
            assertEquals(listOf("c1" to false, "c2" to true), group.members.map { it.channelId to it.deleted })
        }
}
