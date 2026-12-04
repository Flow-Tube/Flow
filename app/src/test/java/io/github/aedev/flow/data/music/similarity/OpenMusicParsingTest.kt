package io.github.aedev.flow.data.music.similarity

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OpenMusicParsingTest {
    @Test
    fun `labs recordings are read by title and artist credit`() {
        val json =
            """[{"recording_mbid":"r1","recording_name":"Near","artist_credit_name":"Other","score":394},
               {"recording_mbid":"r2","recording_name":"","artist_credit_name":"Skip"}]"""

        assertThat(parseLabsRecordings(json)).containsExactly(LabsRecording("r1", "Near", "Other"))
    }

    @Test
    fun `labs similar artists are read by name`() {
        val json = """[{"artist_mbid":"a1","name":"First","score":816},{"artist_mbid":"a2","name":"Second","score":812}]"""

        assertThat(parseLabsSimilarArtists(json)).containsExactly("First", "Second").inOrder()
    }

    @Test
    fun `musicbrainz search prefers the hit with the same name`() {
        val json =
            """{"artists":[{"id":"x","name":"Tate McRae Tribute","score":100},{"id":"y","name":"Tate McRae","score":98}]}"""

        assertThat(parseMusicBrainzArtistId(json, "tate mcrae")).isEqualTo("y")
        assertThat(parseMusicBrainzArtistId(json, "Someone")).isEqualTo("x")
        assertThat(parseMusicBrainzArtistId("""{"artists":[{"id":"z","name":"Other","score":60}]}""", "Someone")).isNull()
    }

    @Test
    fun `musicbrainz artist gives origin, birth, genres by votes and official links only`() {
        val json =
            """{"type":"Person","country":"CA","area":{"name":"Canada"},"begin-area":{"name":"Calgary"},
               "life-span":{"begin":"2003-07-01","ended":false},
               "genres":[{"name":"contemporary r&b","count":2},{"name":"pop","count":6}],
               "relations":[{"type":"official homepage","url":{"resource":"https://example.com/"}},
                            {"type":"discogs","url":{"resource":"https://discogs.example/1"}},
                            {"type":"social network","url":{"resource":"https://social.example/a"}}]}"""

        assertThat(parseMusicBrainzArtist(json))
            .isEqualTo(
                ArtistFacts(
                    type = "Person",
                    area = "Canada",
                    beginArea = "Calgary",
                    beginDate = "2003-07-01",
                    genres = listOf("pop", "contemporary r&b"),
                    links =
                        listOf(
                            ArtistLink("official homepage", "https://example.com/"),
                            ArtistLink("social network", "https://social.example/a"),
                        ),
                ),
            )
    }

    @Test
    fun `the seed recording must be by the artist, its title preferred`() {
        val hits =
            listOf(
                LabsRecording("c", "Greedy Jean", "iWillBattle"),
                LabsRecording("b", "greedy (Live)", "Tate McRae"),
                LabsRecording("a", "Greedy", "Tate McRae & Friend"),
            )

        assertThat(pickRecording(hits, "Tate McRae", "greedy")?.mbid).isEqualTo("a")
        assertThat(pickRecording(hits, "Tate McRae", "unknown")?.mbid).isEqualTo("b")
        assertThat(pickRecording(hits, "Nobody", "greedy")).isNull()
    }

    @Test
    fun `songs are spread across artists in turn, repeats dropped`() {
        val songs = listOf("A" to "1", "A" to "2", "a" to "1", "B" to "1", "A" to "3", "C" to "1")

        assertThat(spreadByArtist(songs, limit = 10))
            .containsExactly("A" to "1", "B" to "1", "C" to "1", "A" to "2", "A" to "3")
            .inOrder()
        assertThat(spreadByArtist(songs, limit = 2)).hasSize(2)
    }
}
