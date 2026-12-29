package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.model.PlaylistInfo
import org.junit.Test

class AccountPlaylistSplitTest {
    private fun playlist(
        id: String,
        own: Boolean = true,
        count: Int = 1,
    ) = AccountLibraryPlaylist(PlaylistInfo(id, id, "", count, "", isPrivate = false, createdAt = 0L), isOwn = own)

    private fun AccountPlaylistSplit.ids() = music.map { it.playlist.id } to videos.map { it.playlist.id }

    @Test
    fun `a playlist YouTube Music lists shows under Music only, the rest under Videos only`() {
        val split =
            splitAccountPlaylists(
                youtube = listOf(playlist("made in YouTube"), playlist("made in YouTube Music"), playlist("course", own = false)),
                youtubeMusic = listOf(playlist("made in YouTube Music")),
                madeAs = emptyMap(),
            )

        assertThat(split.ids()).isEqualTo(listOf("made in YouTube Music") to listOf("made in YouTube", "course"))
    }

    @Test
    fun `a playlist Flow made keeps its kind before and after either list shows it`() {
        val split =
            splitAccountPlaylists(
                youtube = listOf(playlist("flow video"), playlist("flow music")),
                youtubeMusic = listOf(playlist("flow video")),
                madeAs = mapOf("flow video" to false, "flow music" to true, "not listed yet" to true),
            )

        assertThat(split.ids()).isEqualTo(listOf("flow music") to listOf("flow video"))
        assertThat(split.isMusic("flow music")).isTrue()
        assertThat(split.isMusic("flow video")).isFalse()
        assertThat(split.isMusic("not listed yet")).isNull()
    }

    @Test
    fun `YouTube's own or saved mark wins over YouTube Music's`() {
        val split =
            splitAccountPlaylists(
                youtube = listOf(playlist("saved", own = false)),
                youtubeMusic = listOf(playlist("saved", own = true), playlist("only in music", own = false)),
                madeAs = emptyMap(),
            )

        assertThat(split.music.map { it.isOwn }).isEqualTo(listOf(false, false))
        assertThat(split.videos).isEmpty()
    }

    @Test
    fun `an empty playlist stays on the side it showed on while it held something, else goes under Videos`() {
        val youtube =
            listOf(
                playlist("emptied music", count = 0),
                playlist("emptied video", count = 0),
                playlist("new and empty", count = 0),
                playlist("flow music", count = 0),
            )
        // YouTube Music lists every empty playlist, whichever app made it.
        val split =
            splitAccountPlaylists(
                youtube = youtube,
                youtubeMusic = youtube,
                madeAs = mapOf("flow music" to true),
                shownAs = mapOf("emptied music" to true, "emptied video" to false),
            )

        assertThat(split.ids()).isEqualTo(listOf("emptied music", "flow music") to listOf("emptied video", "new and empty"))
    }

    @Test
    fun `the side shown is kept only for the account's own playlists that hold something`() {
        val shown =
            playlistSidesShown(
                youtube = listOf(playlist("music"), playlist("video"), playlist("empty", count = 0), playlist("saved", own = false)),
                youtubeMusic = listOf(playlist("music"), playlist("empty", count = 0), playlist("saved", own = false)),
            )

        assertThat(shown).isEqualTo(mapOf("music" to true, "video" to false))
    }
}
