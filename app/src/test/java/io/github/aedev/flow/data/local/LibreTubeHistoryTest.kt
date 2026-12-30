package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertThrows
import org.junit.Test

class LibreTubeHistoryTest {
    private fun read(json: String) = LibreTubeHistory.read(json.byteInputStream(), NEWEST)

    @Test
    fun `videos listed oldest first come back newest first, a second apart`() {
        val entries = read("""{"watchHistory":[{"videoId":"aaaaaaaaaaa","title":"First"},{"videoId":"bbbbbbbbbbb","title":"Last"}]}""")

        assertThat(entries.map { it.title }).containsExactly("Last", "First").inOrder()
        assertThat(entries.map { it.timestamp }).containsExactly(NEWEST, NEWEST - 1_000L).inOrder()
    }

    @Test
    fun `a video keeps its channel, length and position`() {
        val entry =
            read(
                """
                {"format":"Piped","watchHistory":[{"videoId":"aaaaaaaaaaa","title":"Video","uploadDate":"2026-01-02",
                "uploader":"Someone","uploaderUrl":"$CHANNEL","duration":120,"isShort":true}],
                "watchPositions":[{"videoId":"aaaaaaaaaaa","position":45000}],"preferences":[{"key":"x","value":1}]}
                """.trimIndent(),
            ).single()

        assertThat(entry.channelName).isEqualTo("Someone")
        assertThat(entry.channelId).isEqualTo(CHANNEL)
        assertThat(entry.duration).isEqualTo(120_000L)
        assertThat(entry.position).isEqualTo(45_000L)
        assertThat(entry.isShort).isTrue()
        assertThat(entry.thumbnailUrl).contains("aaaaaaaaaaa")
    }

    @Test
    fun `missing positions, live streams and positions past the end are safe`() {
        val entries =
            read(
                """
                {"watchHistory":[{"videoId":"aaaaaaaaaaa","title":"No position","duration":60},
                {"videoId":"bbbbbbbbbbb","title":"Live","duration":-1},
                {"videoId":"ccccccccccc","title":"Past the end","duration":10}],
                "watchPositions":[{"videoId":"ccccccccccc","position":99000}]}
                """.trimIndent(),
            ).associateBy { it.title }

        assertThat(entries.getValue("No position").position).isEqualTo(0L)
        assertThat(entries.getValue("Live").duration).isEqualTo(0L)
        assertThat(entries.getValue("Past the end").position).isEqualTo(10_000L)
    }

    @Test
    fun `a backup without history is empty, and a video without an id or title is left out`() {
        assertThat(read("""{"subscriptions":[]}""")).isEmpty()
        assertThat(read("""{"watchHistory":null}""")).isEmpty()
        assertThat(read("""{"watchHistory":[{"videoId":"","title":"No id"},{"videoId":"aaaaaaaaaaa"}]}""")).isEmpty()
    }

    @Test
    fun `a file that is not a backup is refused`() {
        assertThrows(SerializationException::class.java) { read("not json") }
    }

    @Test
    fun `a channel is read from a link or a bare id`() {
        assertThat(extractImportedChannelId(CHANNEL)).isEqualTo(CHANNEL)
        assertThat(extractImportedChannelId("https://www.youtube.com/channel/$CHANNEL?x=1")).isEqualTo(CHANNEL)
        assertThat(extractImportedChannelId("https://www.youtube.com/@someone/videos")).isEqualTo("someone")
        assertThat(extractImportedChannelId("someone")).isEmpty()
        assertThat(extractImportedChannelId(null)).isEmpty()
    }

    private companion object {
        const val NEWEST = 1_700_000_000_000L
        const val CHANNEL = "UCaaaaaaaaaaaaaaaaaaaaaa"
    }
}
