package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtworkChoicesTest {
    private val canvas = ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS)
    private val still = ArtworkChoice(source = null)

    @Test
    fun `choices read back as they were written, the still cover included`() {
        val choices = mapOf("a" to canvas, "b" to still)

        assertThat(ArtworkChoices.decode(ArtworkChoices.encode(choices))).isEqualTo(choices)
        assertThat(ArtworkChoices.decode(null)).isEmpty()
        assertThat(ArtworkChoices.decode("not json")).isEmpty()
    }

    @Test
    fun `a source this version does not know drops only its own song`() {
        assertThat(ArtworkChoices.decode("""{"a":{"source":"TIDAL"},"b":{"source":"SPOTIFY_CANVAS","new":1}}"""))
            .containsExactly("b", canvas)
    }

    @Test
    fun `automatic clears a choice, and the oldest goes past the limit`() {
        assertThat(ArtworkChoices.with(mapOf("a" to canvas), "a", null)).isEmpty()

        val full = (1..ArtworkChoices.MAX_SONGS).associate { "song$it" to canvas }
        val next = ArtworkChoices.with(ArtworkChoices.with(full, "song1", still), "new", canvas)
        assertThat(next).hasSize(ArtworkChoices.MAX_SONGS)
        assertThat(next).containsKey("song1")
        assertThat(next).doesNotContainKey("song2")
    }

    @Test
    fun `a restore fills in songs without replacing a current choice`() {
        assertThat(ArtworkChoices.merged(current = mapOf("a" to still), restored = mapOf("a" to canvas, "b" to canvas)))
            .containsExactly("a", still, "b", canvas)
    }
}
