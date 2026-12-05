package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpotifyCsvTest {
    private val englishHeader =
        listOf(
            "Track URI",
            "Track Name",
            "Artist URI(s)",
            "Artist Name(s)",
            "Album URI",
            "Album Name",
            "Album Artist URI(s)",
            "Album Artist Name(s)",
            "Album Release Date",
            "Album Image URL",
            "Disc Number",
            "Track Number",
            "Track Duration (ms)",
            "Track Preview URL",
            "Explicit",
            "Popularity",
            "ISRC",
            "Added By",
            "Added At",
        )

    private val germanHeader =
        listOf(
            "Titel-URI",
            "Titelname",
            "Künstler-URI(s)",
            "Künstlername(n)",
            "Album-URI",
            "Albumname",
            "Albumkünstler-URI(s)",
            "Albumkünstlername(n)",
            "Erscheinungsdatum",
            "Albumbild-URL",
            "Discnummer",
            "Titelnummer",
            "Titeldauer (ms)",
            "Vorschau-URL",
            "Explizit",
            "Beliebtheit",
            "ISRC",
            "Hinzugefügt von",
            "Hinzugefügt am",
        )

    private fun row(
        uri: String,
        title: String,
        artists: String,
        album: String,
        milliseconds: String,
    ) = listOf(
        uri,
        title,
        "spotify:artist:1",
        artists,
        "spotify:album:1",
        album,
        "spotify:artist:1",
        artists,
        "2011-01-01",
        "",
        "1",
        "1",
        milliseconds,
        "",
        "false",
        "50",
        "GBUM71029604",
        "spotify:user:me",
        "2024-03-01T10:00:00Z",
    )

    // Exportify quotes every field and doubles a quote inside one.
    private fun csv(
        header: List<String>,
        vararg rows: List<String>,
    ) = (listOf(header) + rows).joinToString("\n") { fields -> fields.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } } + "\n"

    private fun read(
        name: String,
        text: String,
    ) = SpotifyCsv.read(name, text.byteInputStream(), YouTubeTakeoutCsvBudget())

    @Test
    fun `an English export reads every song in order`() {
        val text =
            csv(
                englishHeader,
                row("spotify:track:1", "Bohemian Rhapsody - Remastered 2011", "Queen", "A Night at the Opera", "354320"),
                row("spotify:track:2", "Under Pressure", "Queen, David Bowie", "Hot Space", "248440"),
            )

        val playlist = read("road_trip.csv", text).single()

        assertThat(playlist.name).isEqualTo("Road trip")
        assertThat(playlist.tracks)
            .containsExactly(
                SpotifyTrack("Bohemian Rhapsody - Remastered 2011", listOf("Queen"), "A Night at the Opera", 354),
                SpotifyTrack("Under Pressure", listOf("Queen", "David Bowie"), "Hot Space", 248),
            ).inOrder()
    }

    @Test
    fun `a newline and a quote inside a title survive`() {
        val text = csv(englishHeader, row("spotify:track:1", "Say \"Hello\"\nAgain", "Ora Vale", "Paper Boats", "200000"))

        assertThat(
            read("mix.csv", text)
                .single()
                .tracks
                .single()
                .title,
        ).isEqualTo("Say \"Hello\"\nAgain")
    }

    @Test
    fun `an escaped comma stays inside the artist's name`() {
        assertThat(SpotifyCsv.artists("""Tyler\, The Creator, Kali Uchis""")).containsExactly("Tyler, The Creator", "Kali Uchis").inOrder()
    }

    @Test
    fun `a translated header is read by place`() {
        val text = csv(germanHeader, row("spotify:track:1", "Atemlos durch die Nacht", "Helene Fischer", "Farbenspiel", "219000"))

        assertThat(read("lieblingssongs.csv", text).single().tracks.single())
            .isEqualTo(SpotifyTrack("Atemlos durch die Nacht", listOf("Helene Fischer"), "Farbenspiel", 219))
    }

    @Test
    fun `a CSV that isn't an Exportify playlist gives nothing`() {
        assertThat(read("subscriptions.csv", "Channel Id,Channel Url,Channel Title\nUC1,https://x,Someone\n")).isEmpty()
    }

    @Test
    fun `local files and podcast episodes are skipped and counted`() {
        val text =
            csv(
                englishHeader,
                row("spotify:local:Ora+Vale:Demos:Rough+Cut:180", "Rough Cut", "Ora Vale", "Demos", "180000"),
                row("spotify:episode:9", "Episode 12", "", "", "3600000"),
                row("spotify:track:3", "Paper Boats", "Ora Vale", "Paper Boats", "212000"),
            )

        val playlist = read("liked_songs.csv", text).single()

        assertThat(playlist.name).isEqualTo("Liked songs")
        assertThat(playlist.tracks.map { it.title }).containsExactly("Paper Boats")
        assertThat(playlist.skipped).isEqualTo(2)
    }

    @Test
    fun `an Export All archive gives a playlist per CSV and leaves saved albums out`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun put(
                name: String,
                text: String,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            put("spotify_playlists/", "")
            put(
                "spotify_playlists/morning_run.csv",
                csv(englishHeader, row("spotify:track:1", "Heroes", "David Bowie", "Heroes", "371000")),
            )
            put("spotify_playlists/liked.csv", csv(englishHeader, row("spotify:track:2", "Yellow", "Coldplay", "Parachutes", "266000")))
            put("spotify_playlists/saved_albums.csv", "Album URI,Album Name\nspotify:album:1,Heroes\n")
            put("__MACOSX/spotify_playlists/._liked.csv", "binary")
        }

        val playlists = SpotifyCsv.read("spotify_playlists.zip", bytes.toByteArray().inputStream(), YouTubeTakeoutCsvBudget())

        assertThat(playlists.map { it.name }).containsExactly("Morning run", "Liked").inOrder()
        assertThat(playlists.map { it.tracks.single().title }).containsExactly("Heroes", "Yellow").inOrder()
    }

    @Test
    fun `a playlist stops taking songs at the limit`() {
        val rows = (1..SPOTIFY_MAX_SONGS_PER_PLAYLIST + 2).map { row("spotify:track:$it", "Song $it", "Ora Vale", "", "200000") }

        val playlist = read("huge.csv", csv(englishHeader, *rows.toTypedArray())).single()

        assertThat(playlist.tracks).hasSize(SPOTIFY_MAX_SONGS_PER_PLAYLIST)
        assertThat(playlist.overLimit).isEqualTo(2)
    }

    @Test
    fun `an older export with fewer columns is read by its English names`() {
        val header = listOf("Track URI", "Track Name", "Album Name", "Artist Name(s)", "Release Date", "Duration (ms)")
        val text = csv(header, listOf("spotify:track:1", "Midnight City", "Hurry Up, We're Dreaming", "M83", "2011-10-18", "243960"))

        assertThat(read("synth.csv", text).single().tracks.single())
            .isEqualTo(SpotifyTrack("Midnight City", listOf("M83"), "Hurry Up, We're Dreaming", 244))
    }
}
