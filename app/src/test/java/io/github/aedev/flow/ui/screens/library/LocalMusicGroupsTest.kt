package io.github.aedev.flow.ui.screens.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.localmedia.LocalLibrary
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import io.github.aedev.flow.data.localmedia.LocalMediaSettings
import io.github.aedev.flow.data.localmedia.SavedLocalFilters
import io.github.aedev.flow.ui.components.shared.MediaKind
import org.junit.Test

class LocalMusicGroupsTest {
    private fun song(
        id: Long,
        title: String,
        album: String = "",
        albumId: Long = 0L,
        artist: String = "",
        albumArtist: String = "",
        track: Int = 0,
        folder: String = "Music",
    ) = LocalMediaItem(
        id = id,
        isVideo = false,
        contentUri = "",
        title = title,
        durationMs = 200_000,
        sizeBytes = 1,
        dateAddedMs = id,
        folderId = folder,
        folderName = folder,
        artist = artist,
        album = album,
        albumId = albumId,
        albumArtist = albumArtist,
        track = track,
    )

    @Test
    fun `an album plays in track order, untagged tracks last`() {
        val songs =
            listOf(
                song(1, "Three", album = "Night", albumId = 7, track = 3),
                song(2, "Bonus", album = "Night", albumId = 7),
                song(3, "One", album = "Night", albumId = 7, track = 1),
            )

        assertThat(
            songs
                .albums()
                .single()
                .items
                .map { it.title },
        ).containsExactly("One", "Three", "Bonus").inOrder()
    }

    @Test
    fun `a disc-coded track sorts with bare track numbers, disc by disc`() {
        val songs =
            listOf(
                song(1, "Disc two opener", album = "Set", albumId = 9, track = 2001),
                song(2, "Three", album = "Set", albumId = 9, track = 3),
                song(3, "Two", album = "Set", albumId = 9, track = 1002),
            )

        assertThat(
            songs
                .albums()
                .single()
                .items
                .map { it.title },
        ).containsExactly("Two", "Three", "Disc two opener").inOrder()
    }

    @Test
    fun `albums are named A to Z and credit their one artist`() {
        val songs =
            listOf(
                song(1, "a", album = "Zebra", albumId = 2, artist = "X"),
                song(2, "b", album = "apple", albumId = 1, artist = "Y", albumArtist = "Band"),
            )

        val albums = songs.albums()

        assertThat(albums.map { it.name }).containsExactly("apple", "Zebra").inOrder()
        assertThat(albums.first().subtitle).isEqualTo("Band")
    }

    @Test
    fun `a song with no album joins its folder`() {
        val albums = listOf(song(1, "a", folder = "Voice"), song(2, "b", folder = "Voice")).albums()

        assertThat(albums.single().name).isEqualTo("Voice")
        assertThat(albums.single().items).hasSize(2)
    }

    @Test
    fun `artists group by album artist first, ignoring case`() {
        val songs =
            listOf(
                song(1, "a", artist = "Guest", albumArtist = "Band"),
                song(2, "b", artist = "band"),
                song(3, "c", artist = "Solo"),
            )

        val artists = songs.artists()

        assertThat(artists.map { it.items.size }).containsExactly(2, 1).inOrder()
        assertThat(artists.map { it.name }).containsExactly("Band", "Solo").inOrder()
    }

    @Test
    fun `untagged songs share one nameless artist, listed last, and never take a folder's name`() {
        val songs =
            listOf(
                song(1, "a", folder = "MiShare"),
                song(2, "b", folder = "Download"),
                song(3, "c", artist = "Adele"),
            )

        val artists = songs.artists()

        assertThat(artists.map { it.name }).containsExactly("Adele", "").inOrder()
        assertThat(artists.last().items).hasSize(2)
        assertThat(songs.albums().map { it.subtitle }.toSet()).doesNotContain("MiShare")
    }

    @Test
    fun `an open album keeps track order whatever the sort`() {
        val songs =
            listOf(
                song(1, "Zed", album = "Night", albumId = 7, track = 1),
                song(2, "Alpha", album = "Night", albumId = 7, track = 2),
            )
        val selection =
            LocalMediaSelection(
                kind = MediaKind.Music,
                view = LocalView.ALBUMS,
                openFolderId = songs.albums().single().id,
                filters = LocalFilters(sort = LocalSort.NAME),
            )

        val state = buildState(LocalLibrary(music = songs), LocalMediaSettings(minAudioSeconds = 0), LocalPlayback(), selection, 0L)

        assertThat(state.items.map { it.title }).containsExactly("Zed", "Alpha").inOrder()
    }

    @Test
    fun `saved filters come back, and an unknown name keeps the default`() {
        val saved = LocalFilters(sort = LocalSort.SIZE, portraitOnly = true, favouritesOnly = true, query = "x").toSaved()

        assertThat(
            LocalFilters().restoring(saved),
        ).isEqualTo(LocalFilters(sort = LocalSort.SIZE, portraitOnly = true, favouritesOnly = true))
        assertThat(LocalFilters().restoring(SavedLocalFilters(sort = "GONE")).sort).isEqualTo(LocalSort.DATE_ADDED)
    }

    private fun sorted(
        sort: LocalSort,
        vararg songs: LocalMediaItem,
    ) = songs.toList().applyLocalFilters(LocalFilters(sort = sort), LocalPlayback(), nowMs = 0).map { it.title }

    @Test
    fun `the album sort keeps each album in track order and untagged songs last`() {
        val order =
            sorted(
                LocalSort.ALBUM,
                song(1, "Loose"),
                song(2, "B side", album = "Beta", albumId = 2, track = 2),
                song(3, "Opener", album = "alpha", albumId = 1, track = 1),
                song(4, "A side", album = "Beta", albumId = 2, track = 1),
                song(5, "Closer", album = "alpha", albumId = 1, track = 2),
            )

        assertThat(order).containsExactly("Opener", "Closer", "A side", "B side", "Loose").inOrder()
    }

    @Test
    fun `the artist sort groups by credited artist, then album and track`() {
        val order =
            sorted(
                LocalSort.ARTIST,
                song(1, "Feature", album = "Hits", albumId = 1, artist = "Guest", albumArtist = "Band", track = 2),
                song(2, "Solo", album = "Alone", albumId = 2, artist = "Aria", track = 1),
                song(3, "Anthem", album = "Hits", albumId = 1, artist = "Band", track = 1),
                song(4, "Nobody's"),
            )

        assertThat(order).containsExactly("Solo", "Anthem", "Feature", "Nobody's").inOrder()
    }

    @Test
    fun `videos ignore a songs-only sort and the Videos tab does not offer it`() {
        assertThat(LocalSort.ALBUM.on(isVideos = true)).isEqualTo(LocalSort.DATE_ADDED)
        assertThat(LocalSort.ARTIST.on(isVideos = false)).isEqualTo(LocalSort.ARTIST)
        assertThat(LocalSort.offered(isVideos = true)).containsNoneOf(LocalSort.ALBUM, LocalSort.ARTIST)
        assertThat(LocalSort.offered(isVideos = false)).containsAtLeast(LocalSort.ALBUM, LocalSort.ARTIST)
    }

    @Test
    fun `the Videos-only filters leave songs alone`() {
        val played = LocalPlayback(fraction = mapOf("local_1" to 1f), lastPlayedMs = mapOf("local_1" to 1L))
        val videoFilters = LocalFilters(portraitOnly = true, unwatchedOnly = true)
        val songs = listOf(song(1, "Played"), song(2, "Fresh"))

        assertThat(songs.applyLocalFilters(videoFilters, played, nowMs = 0).map { it.title }).containsExactly("Played", "Fresh")
    }
}
