package io.github.aedev.flow.data.video.downloader.tags

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.response.VideoChapter
import org.junit.Test

class DownloadChaptersTest {
    @Test
    fun `chapters survive the tag round trip`() {
        val chapters = listOf(DownloadChapter("Intro", 0), DownloadChapter("Part \"two\" 🎵", 95))

        assertThat(DownloadChapters.decode(DownloadChapters.encode(chapters))).isEqualTo(chapters)
    }

    @Test
    fun `a missing or broken tag gives no chapters`() {
        assertThat(DownloadChapters.decode(null)).isEmpty()
        assertThat(DownloadChapters.decode("")).isEmpty()
        assertThat(DownloadChapters.decode("not json")).isEmpty()
        assertThat(DownloadChapters.decode("""{"title":"x"}""")).isEmpty()
    }

    @Test
    fun `untitled or negative entries in a stored list are dropped`() {
        val raw = """[{"title":"","startSeconds":0},{"title":"Ok","startSeconds":10},{"title":"Bad","startSeconds":-1}]"""

        assertThat(DownloadChapters.decode(raw)).containsExactly(DownloadChapter("Ok", 10))
    }

    @Test
    fun `kept chapters are titled, ordered, one per start and trimmed to size`() {
        val long = "x".repeat(DownloadChapters.TITLE_MAX_CHARS + 50)
        val kept =
            DownloadChapters.from(
                listOf(
                    VideoChapter("Second", 60, thumbnailUrl = "https://example.invalid/t.jpg"),
                    VideoChapter(" First ", 0),
                    VideoChapter("Duplicate start", 60),
                    VideoChapter("  ", 30),
                    VideoChapter(long, 90),
                ),
            )

        assertThat(kept.map { it.startSeconds }).containsExactly(0, 60, 90).inOrder()
        assertThat(kept.first().title).isEqualTo("First")
        assertThat(kept.last().title).hasLength(DownloadChapters.TITLE_MAX_CHARS)
    }

    @Test
    fun `a very long chapter list is capped`() {
        val many = (0 until DownloadChapters.MAX_CHAPTERS + 20).map { VideoChapter("C$it", it) }

        assertThat(DownloadChapters.from(many)).hasSize(DownloadChapters.MAX_CHAPTERS)
    }

    @Test
    fun `stored chapters read back as the player's chapters`() {
        assertThat(listOf(DownloadChapter("Intro", 5)).toVideoChapters()).containsExactly(VideoChapter("Intro", 5))
    }
}
