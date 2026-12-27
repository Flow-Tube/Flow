package io.github.aedev.flow.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LimusicLyricsProviderTest {
    private val videoId = "Abc123_-xyZ"

    private fun body(
        lines: String,
        id: String = videoId,
        instrumental: Boolean = false,
    ) = """{"video_id":"$id","origin":"community","revision":3,"authors":["someone"],"singers":{"v1":"Lead","v2":"Guest"},
        |"instrumental":$instrumental,"lines":[$lines]}
        """.trimMargin()

    private val wordSynced =
        """
        {"time_ms":1000,"end_time_ms":3000,"text":"Hello bright world","agent":"v1","romanized":"haro","words":[
          {"text":"Hel","start_ms":1000,"end_ms":1200},{"text":"lo ","start_ms":1200,"end_ms":1500},
          {"text":"bright ","start_ms":1500,"end_ms":2000},{"text":"world","start_ms":2000,"end_ms":3000},
          {"text":"(oh ","start_ms":2200,"end_ms":2500,"bg":true},{"text":"yeah)","start_ms":2500,"end_ms":2900,"bg":true}]},
        {"time_ms":4000,"end_time_ms":5000,"text":"Second line","agent":"v2"}
        """.trimIndent()

    @Test
    fun `word parts join into words and backing vocals become their own background line`() {
        val entries = LimusicLyricsProvider.parse(body(wordSynced), videoId)

        assertThat(entries.map { it.time }).containsExactly(1000L, 2200L, 4000L).inOrder()
        val lead = entries[0]
        assertThat(lead.text).isEqualTo("Hello bright world")
        assertThat(lead.words)
            .containsExactly(
                WordTimestamp("Hello", 1000L, 1500L),
                WordTimestamp("bright", 1500L, 2000L),
                WordTimestamp("world", 2000L, 3000L),
            ).inOrder()
        assertThat(lead.agent).isEqualTo("v1")
        assertThat(lead.romanization).isEqualTo("haro")
        assertThat(lead.isBackground).isFalse()

        val backing = entries[1]
        assertThat(backing.text).isEqualTo("(oh yeah)")
        assertThat(backing.isBackground).isTrue()
        assertThat(backing.words).containsExactly(WordTimestamp("(oh", 2200L, 2500L), WordTimestamp("yeah)", 2500L, 2900L)).inOrder()
    }

    @Test
    fun `a line-timed line keeps its singer and has no words`() {
        val line = LimusicLyricsProvider.parse(body(wordSynced), videoId).last()

        assertThat(line).isEqualTo(LyricsEntry(time = 4000L, text = "Second line", agent = "v2"))
    }

    @Test
    fun `lyrics with no timing at all are plain text`() {
        val entries =
            LimusicLyricsProvider.parse(body("""{"text":"First"},{"text":" "},{"text":"Second"}"""), videoId)

        assertThat(entries).containsExactly(LyricsEntry(time = 0L, text = "First\nSecond"))
    }

    @Test
    fun `another video's lyrics, an instrumental, or no lines are no lyrics`() {
        assertThat(LimusicLyricsProvider.parse(body(wordSynced, id = "Zzz999_-abc"), videoId)).isEmpty()
        assertThat(LimusicLyricsProvider.parse(body(wordSynced, instrumental = true), videoId)).isEmpty()
        assertThat(LimusicLyricsProvider.parse(body(""), videoId)).isEmpty()
    }

    @Test
    fun `limusic is asked right after youtube music, also in an order saved before it existed`() {
        assertThat(LyricsProviderOrder.DEFAULT.take(2)).containsExactly("YouTube", "Limusic").inOrder()

        val resolved = LyricsProviderOrder.resolve("LrcLib,YouTube,BetterLyrics")
        assertThat(resolved.indexOf("Limusic")).isEqualTo(resolved.indexOf("YouTube") + 1)
    }
}
