package io.github.aedev.flow.innertube

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class MusicVideoFactsTest {
    private fun facts(body: String) = Json.parseToJsonElement(body).jsonObject.toMusicVideoFacts()

    @Test
    fun `reads the video's own type and length`() {
        assertThat(facts("""{"videoDetails":{"lengthSeconds":"299","musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}"""))
            .isEqualTo(MusicVideoFacts("MUSIC_VIDEO_TYPE_OMV", 299))
    }

    @Test
    fun `a real episode has no type, and an empty answer has nothing`() {
        assertThat(facts("""{"videoDetails":{"lengthSeconds":"1370"}}""")).isEqualTo(MusicVideoFacts(null, 1370))
        assertThat(facts("{}")).isEqualTo(MusicVideoFacts(null, null))
    }
}
