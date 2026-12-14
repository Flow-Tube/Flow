package io.github.aedev.flow.ui.components.music.section

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.MusicPlaylist
import org.junit.Test

class MusicHomeYourPlaylistsTest {
    private val mix = MusicPlaylist(id = "p1", title = "Mix", thumbnailUrl = "", trackCount = 4)
    private val liked = MusicPlaylist(id = PlaylistRepository.LIKED_MUSIC_ID, title = "", thumbnailUrl = "", trackCount = 2)

    private fun like(
        id: String,
        thumbnail: String,
    ) = LikedVideoInfo(videoId = id, title = id, thumbnail = thumbnail, channelName = "", likedAt = 0L, isMusic = true)

    @Test
    fun `the Liked music card comes before the playlists`() {
        assertThat(yourPlaylists(liked, listOf(mix), emptySet())).containsExactly(liked, mix).inOrder()
    }

    @Test
    fun `the account's Songs card sits right after Liked music`() {
        val songs = MusicPlaylist(id = "FEmusic_liked_videos", title = "Songs", thumbnailUrl = "", trackCount = 3)
        assertThat(yourPlaylists(liked, listOf(mix), emptySet(), songs)).containsExactly(liked, songs, mix).inOrder()
    }

    @Test
    fun `its own switch hides only the card`() {
        assertThat(yourPlaylists(liked, listOf(mix), setOf(MusicHomeShelf.LIKED_MUSIC))).containsExactly(mix)
    }

    @Test
    fun `hiding Your playlists hides the card too`() {
        assertThat(yourPlaylists(liked, listOf(mix), setOf(MusicHomeShelf.YOUR_PLAYLISTS))).isEmpty()
    }

    @Test
    fun `liked songs alone are enough for the shelf`() {
        assertThat(yourPlaylists(liked, emptyList(), emptySet())).containsExactly(liked)
    }

    @Test
    fun `no likes means no card`() {
        assertThat(likedMusicCard(emptyList())).isNull()
        assertThat(yourPlaylists(likedMusicCard(emptyList()), emptyList(), emptySet())).isEmpty()
    }

    @Test
    fun `the card shows the newest like's cover and the song count`() {
        val card = likedMusicCard(listOf(like("new", "https://i/new.jpg"), like("old", "https://i/old.jpg")))

        assertThat(card?.id).isEqualTo(PlaylistRepository.LIKED_MUSIC_ID)
        assertThat(card?.thumbnailUrl).isEqualTo("https://i/new.jpg")
        assertThat(card?.trackCount).isEqualTo(2)
    }

    @Test
    fun `the signed-in account's liked songs count, with YouTube's total for those not read yet`() {
        fun song(id: String) =
            Video(
                id = id,
                title = id,
                channelName = "",
                channelId = "",
                thumbnailUrl = "https://i/$id.jpg",
                duration = 0,
                viewCount = 0,
                uploadDate = "",
            )
        val account = AccountListRead(videos = listOf(song("new"), song("a1"), song("a2")), total = 197, hasMore = true)

        val card = likedMusicCard(listOf(like("new", "https://i/new-local.jpg")), account)
        val accountOnly = likedMusicCard(emptyList(), account)

        assertThat(card?.trackCount).isEqualTo(197)
        assertThat(card?.thumbnailUrl).isEqualTo("https://i/new-local.jpg")
        assertThat(accountOnly?.trackCount).isEqualTo(197)
        assertThat(accountOnly?.thumbnailUrl).isEqualTo("https://i/new.jpg")
    }
}
