package io.github.aedev.flow.sync.mapping

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.sync.canonical.CanonicalPlaylist
import io.github.aedev.flow.sync.canonical.CanonicalPlaylistItem
import io.github.aedev.flow.sync.merge.PlaylistMerger
import org.junit.Test

class PlaylistMapperTest {
    private val hlc = "1000:0:aaaaaaaa"

    private fun playlist(
        id: String,
        isUserCreated: Boolean,
    ) = PlaylistEntity(
        id = id,
        name = id,
        description = "",
        thumbnailUrl = "",
        isPrivate = false,
        createdAt = 1L,
        isUserCreated = isUserCreated,
    )

    @Test
    fun watch_later_stays_local_after_taking_the_desktop_flags() {
        val desktopWatchLater =
            CanonicalPlaylist(
                syncId = CanonicalPlaylist.RESERVED_WATCH_LATER,
                title = "Watch Later",
                isUserCreated = false,
                isProtected = true,
                updatedHlc = hlc,
            )
        val stored = PlaylistMapper.toPlaylistEntity(desktopWatchLater, PlaylistMapper.WATCH_LATER_ID)

        val sent = PlaylistMapper.toCanonical(stored, emptyList(), hlc)

        assertThat(sent.syncId).isEqualTo(CanonicalPlaylist.RESERVED_WATCH_LATER)
        assertThat(sent.origin).isEqualTo(CanonicalPlaylist.ORIGIN_LOCAL)
        assertThat(sent.youtubeId).isNull()
        assertThat(sent.isProtected).isTrue()
    }

    @Test
    fun a_saved_youtube_playlist_keeps_its_youtube_id() {
        val sent = PlaylistMapper.toCanonical(playlist("PLabc", isUserCreated = false), emptyList(), hlc)

        assertThat(sent.origin).isEqualTo(CanonicalPlaylist.ORIGIN_YOUTUBE)
        assertThat(sent.youtubeId).isEqualTo("PLabc")
    }

    @Test
    fun device_files_stay_out_of_a_synced_playlist() {
        val items =
            listOf("dQw4w9WgXcQ", "local_42").mapIndexed { index, id ->
                PlaylistMapper.ItemSource(PlaylistVideoCrossRef(playlistId = "p", videoId = id, position = index.toLong()), null)
            }

        val sent = PlaylistMapper.toCanonical(playlist("p", isUserCreated = true), items, hlc)

        assertThat(sent.items.map { it.videoId }).containsExactly("dQw4w9WgXcQ")
    }

    @Test
    fun a_merge_keeps_device_files_it_never_saw() {
        val existing =
            listOf("dQw4w9WgXcQ", "aaaaaaaaaaa", "local_42").mapIndexed { index, id ->
                PlaylistVideoCrossRef(playlistId = "p", videoId = id, position = index.toLong())
            }

        val stale = PlaylistMapper.staleRefs(existing, merged = setOf("dQw4w9WgXcQ"))

        assertThat(stale.map { it.videoId }).containsExactly("aaaaaaaaaaa")
    }

    private fun ref(
        videoId: String,
        position: Long,
        addedAt: Long,
    ) = PlaylistMapper.ItemSource(PlaylistVideoCrossRef("p", videoId, position, addedAt), null)

    private fun sent(vararg refs: PlaylistMapper.ItemSource) =
        PlaylistMapper.toCanonical(playlist("p", isUserCreated = true), refs.toList(), hlc)

    @Test
    fun the_added_date_is_sent_whatever_the_order() {
        val dates = sent(ref("aaaaaaaaaaa", 0L, 5_000L), ref("bbbbbbbbbbb", 1L, 9_000L)).items.associate { it.videoId to it.addedAtMs }

        assertThat(dates).containsExactly("aaaaaaaaaaa", 5_000L, "bbbbbbbbbbb", 9_000L)
    }

    @Test
    fun an_undated_row_uses_its_newest_first_position_or_nothing() {
        val dates = sent(ref("aaaaaaaaaaa", -7_000L, 0L), ref("bbbbbbbbbbb", 1L, 0L)).items.associate { it.videoId to it.addedAtMs }

        assertThat(dates).containsExactly("aaaaaaaaaaa", 7_000L, "bbbbbbbbbbb", 0L)
    }

    @Test
    fun a_sync_never_stamps_its_own_time_on_a_video() {
        val stored = PlaylistMapper.toCrossRefs(sent(ref("aaaaaaaaaaa", 0L, 5_000L), ref("bbbbbbbbbbb", 1L, 0L)), "p")

        assertThat(stored.map { it.addedAt }).containsExactly(5_000L, 0L).inOrder()
    }

    @Test
    fun a_merge_with_an_older_version_that_sends_no_date_keeps_the_known_one() {
        val mine = sent(ref("aaaaaaaaaaa", 0L, 5_000L))
        val theirs = mine.copy(items = mine.items.map { it.copy(addedAtMs = 0L, hlc = "2000:0:bbbbbbbb") }, updatedHlc = "2000:0:bbbbbbbb")

        val stored = PlaylistMapper.toCrossRefs(PlaylistMerger.mergeOne(mine, theirs), "p")

        assertThat(stored.single().addedAt).isEqualTo(5_000L)
    }

    @Test
    fun `a synced video has no publish date, not the time of the sync`() {
        val playlist = CanonicalPlaylist(syncId = "s", items = listOf(CanonicalPlaylistItem(videoId = "v", title = "t")))

        assertThat(PlaylistMapper.toVideoEntities(playlist).single().timestamp).isEqualTo(0L)
    }
}
