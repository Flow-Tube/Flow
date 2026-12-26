package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.text.style.TextAlign
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsLineDirectionTest {
    @Test
    fun `a latin line keeps start on the left`() {
        assertThat(lyricLineAlign(TextAlign.Start, "Hello there")).isEqualTo(TextAlign.Left)
        assertThat(lyricLineAlign(TextAlign.End, "Hello there")).isEqualTo(TextAlign.Right)
    }

    @Test
    fun `a pashto line puts start on the right`() {
        assertThat(lyricLineAlign(TextAlign.Start, "زه دې مینه")).isEqualTo(TextAlign.Right)
        assertThat(lyricLineAlign(TextAlign.End, "زه دې مینه")).isEqualTo(TextAlign.Left)
    }

    @Test
    fun `the first strong letter decides a mixed line`() {
        assertThat(lyricLineAlign(TextAlign.Start, "(2) مینه love")).isEqualTo(TextAlign.Right)
        assertThat(lyricLineAlign(TextAlign.Start, "love مینه")).isEqualTo(TextAlign.Left)
    }

    @Test
    fun `centre and fixed sides pass through`() {
        assertThat(lyricLineAlign(TextAlign.Center, "مینه")).isEqualTo(TextAlign.Center)
        assertThat(lyricLineAlign(TextAlign.Left, "مینه")).isEqualTo(TextAlign.Left)
    }
}
