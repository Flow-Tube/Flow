package io.github.aedev.flow.sync.apply

import io.github.aedev.flow.data.profile.RollbackPart
import io.github.aedev.flow.sync.protocol.SyncCollection
import org.junit.Assert.assertEquals
import org.junit.Test

class RollbackPartsTest {
    @Test
    fun a_likes_only_payload_backs_up_likes_only() {
        assertEquals(setOf(RollbackPart.LIKES), rollbackParts(listOf(SyncCollection.LIKES)))
    }

    @Test
    fun room_collections_need_no_backup() {
        val room = listOf(SyncCollection.WATCH_HISTORY, SyncCollection.SUBSCRIPTIONS, SyncCollection.NOTES, SyncCollection.PLAYLISTS)
        assertEquals(emptySet<RollbackPart>(), rollbackParts(room))
    }

    @Test
    fun each_other_store_is_backed_up_once_and_alone() {
        val cases =
            mapOf(
                SyncCollection.LIKES to RollbackPart.LIKES,
                SyncCollection.SUBSCRIBED_CHANNELS to RollbackPart.SUBSCRIBED_CHANNELS,
                SyncCollection.SETTINGS to RollbackPart.SETTINGS,
                SyncCollection.FLOW_NEURO_BRAIN to RollbackPart.VIDEO_BRAIN,
                SyncCollection.MUSIC_BRAIN to RollbackPart.MUSIC_BRAIN,
            )
        cases.forEach { (collection, part) ->
            assertEquals(collection, setOf(part), rollbackParts(listOf(collection, SyncCollection.WATCH_HISTORY)))
        }
        assertEquals(RollbackPart.entries.toSet(), rollbackParts(SyncCollection.ANDROID_SYNCABLE))
    }
}
