package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.artwork.ArtworkSource.APPLE_MUSIC
import io.github.aedev.flow.data.music.artwork.ArtworkSource.MUSIC_VIDEO
import io.github.aedev.flow.data.music.artwork.ArtworkSource.SPOTIFY_CANVAS
import org.junit.Test

class ArtworkSourceTest {
    private fun legacy(
        source: String?,
        canvasFirst: Boolean = false,
        musicVideo: Boolean = false,
    ) = ArtworkSourceOrder.resolve(stored = null, source, canvasFirst, musicVideo)

    @Test
    fun `nothing saved asks apple music only, as before`() {
        assertThat(ArtworkSourceOrder.Default.enabledSources).containsExactly(APPLE_MUSIC)
        assertThat(ArtworkSourceOrder.Default.map { it.source }).containsExactly(APPLE_MUSIC, SPOTIFY_CANVAS, MUSIC_VIDEO).inOrder()
        assertThat(legacy(null)).isEqualTo(ArtworkSourceOrder.Default)
        assertThat(legacy("TIDAL")).isEqualTo(ArtworkSourceOrder.Default)
    }

    @Test
    fun `the old single source choices keep asking the same sources in the same order`() {
        assertThat(legacy("APPLE_MUSIC").enabledSources).containsExactly(APPLE_MUSIC)
        assertThat(legacy("SPOTIFY_CANVAS").enabledSources).containsExactly(SPOTIFY_CANVAS)
        assertThat(legacy("BOTH").enabledSources).containsExactly(APPLE_MUSIC, SPOTIFY_CANVAS).inOrder()
        assertThat(legacy("BOTH", canvasFirst = true).enabledSources).containsExactly(SPOTIFY_CANVAS, APPLE_MUSIC).inOrder()
    }

    @Test
    fun `the old music video switch puts music videos last`() {
        assertThat(legacy("BOTH", canvasFirst = true, musicVideo = true).enabledSources)
            .containsExactly(SPOTIFY_CANVAS, APPLE_MUSIC, MUSIC_VIDEO)
            .inOrder()
        assertThat(legacy("SPOTIFY_CANVAS", musicVideo = true).enabledSources).containsExactly(SPOTIFY_CANVAS, MUSIC_VIDEO).inOrder()
    }

    @Test
    fun `a saved list wins over the old choices and survives a round trip`() {
        val ranked =
            listOf(
                RankedArtworkSource(MUSIC_VIDEO, true),
                RankedArtworkSource(SPOTIFY_CANVAS, false),
                RankedArtworkSource(APPLE_MUSIC, true),
            )
        val stored = ArtworkSourceOrder.encode(ranked)
        assertThat(ArtworkSourceOrder.resolve(stored, "SPOTIFY_CANVAS", legacyCanvasFirst = true, legacyMusicVideo = false))
            .isEqualTo(ranked)
    }

    @Test
    fun `unknown and repeated sources are dropped and missing ones join the end switched off`() {
        assertThat(ArtworkSourceOrder.decode("TIDAL:1,SPOTIFY_CANVAS:1,SPOTIFY_CANVAS:0"))
            .containsExactly(
                RankedArtworkSource(SPOTIFY_CANVAS, true),
                RankedArtworkSource(APPLE_MUSIC, false),
                RankedArtworkSource(MUSIC_VIDEO, false),
            ).inOrder()
        assertThat(ArtworkSourceOrder.decode("TIDAL:1")).isNull()
    }
}
