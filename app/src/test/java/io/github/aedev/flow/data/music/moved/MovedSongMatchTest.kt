package io.github.aedev.flow.data.music.moved

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.response.ResolveUrlResponse
import kotlinx.serialization.json.Json
import org.junit.Test

class MovedSongMatchTest {
    private val old = SongFacts("Supernova", listOf("aespa - Topic"), 179)
    private val new = SongFacts("Supernova", listOf("aespa"), 179)

    @Test
    fun `a topic channel matches the artist it belongs to`() {
        assertThat(MovedSongMatch.isSameSong(old, new)).isTrue()
    }

    @Test
    fun `the length may differ by two seconds and no more`() {
        assertThat(MovedSongMatch.isSameSong(old, new.copy(durationSeconds = 181))).isTrue()
        assertThat(MovedSongMatch.isSameSong(old, new.copy(durationSeconds = 176))).isFalse()
        assertThat(MovedSongMatch.isSameSong(old, new.copy(durationSeconds = 0))).isFalse()
    }

    @Test
    fun `another version of the title is another song`() {
        assertThat(MovedSongMatch.isSameSong(old, new.copy(title = "Supernova (Live)"))).isFalse()
        assertThat(MovedSongMatch.isSameSong(old, new.copy(title = "Supernova - Remastered"))).isFalse()
    }

    @Test
    fun `another artist is another song`() {
        assertThat(MovedSongMatch.isSameSong(old, new.copy(artists = listOf("Supernova Tribute Band")))).isFalse()
        assertThat(MovedSongMatch.isSameSong(old, new.copy(artists = emptyList()))).isFalse()
    }

    @Test
    fun `case, full-width letters and spacing are folded`() {
        val cjk = SongFacts("这样很好 (Isha's Song)  (from the series Arcane League of Legends)", listOf("Eason Chan - Topic"), 265)
        val moved = SongFacts("这样很好 (Isha's Song) (from the series Arcane League of Legends)", listOf("EASON CHAN"), 265)

        assertThat(MovedSongMatch.isSameSong(cjk, moved)).isTrue()
        assertThat(MovedSongMatch.isSameSong(old, new.copy(title = "ＳＵＰＥＲＮＯＶＡ"))).isTrue()
    }

    @Test
    fun `a channel named after every credited artist matches`() {
        val duet = SongFacts("Die With A Smile", listOf("Lady Gaga, Bruno Mars"), 252)

        assertThat(MovedSongMatch.isSameSong(duet, duet.copy(artists = listOf("Lady Gaga", "Bruno Mars")))).isTrue()
    }

    @Test
    fun `only another valid id counts as a move`() {
        assertThat(MovedSongMatch.movedTo("G8YNFjruzPk", "LCIs3JXb5Aw")).isEqualTo("LCIs3JXb5Aw")
        assertThat(MovedSongMatch.movedTo("G8YNFjruzPk", "G8YNFjruzPk")).isNull()
        assertThat(MovedSongMatch.movedTo("G8YNFjruzPk", null)).isNull()
        assertThat(MovedSongMatch.movedTo("G8YNFjruzPk", "PLxyz")).isNull()
    }

    @Test
    fun `the new id is read from the resolved watch endpoint`() {
        val json =
            """{"responseContext":{},"endpoint":{"clickTrackingParams":"x","watchEndpoint":{"videoId":"LCIs3JXb5Aw"}}}"""

        val response = Json { ignoreUnknownKeys = true }.decodeFromString<ResolveUrlResponse>(json)

        assertThat(response.endpoint?.watchEndpoint?.videoId).isEqualTo("LCIs3JXb5Aw")
    }
}
