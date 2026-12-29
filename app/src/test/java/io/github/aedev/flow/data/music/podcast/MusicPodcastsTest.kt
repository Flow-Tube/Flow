package io.github.aedev.flow.data.music.podcast

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import org.junit.Test

class MusicPodcastsTest {
    private val hour = 60 * 60_000L

    private fun entry(
        id: String,
        position: Long,
        playedAt: Long = 0L,
        duration: Long = hour,
    ) = VideoHistoryEntry(
        videoId = id,
        position = position,
        duration = duration,
        timestamp = playedAt,
        title = id,
        thumbnailUrl = "",
        channelName = "Show",
        isMusic = true,
    )

    @Test
    fun `an episode keeps its show when it is played again from a place that does not name it`() {
        val podcasts = MusicPodcasts().withEpisode("e1", "PLshow")

        assertThat(podcasts.withEpisode("e1", "")).isSameInstanceAs(podcasts)
        assertThat(MusicPodcasts().withEpisode("e1", "").withEpisode("e1", "PLshow").episodes).containsExactly("e1", "PLshow")
    }

    @Test
    fun `only the newest episodes are kept`() {
        val full = (1..MusicPodcasts.MAX_EPISODES + 5).fold(MusicPodcasts()) { podcasts, i -> podcasts.withEpisode("e$i", "") }

        assertThat(full.episodes).hasSize(MusicPodcasts.MAX_EPISODES)
        assertThat(full.episodes.keys.first()).isEqualTo("e6")
        assertThat(full.episodes.keys.last()).isEqualTo("e${MusicPodcasts.MAX_EPISODES + 5}")
    }

    @Test
    fun `unfinished episodes come newest first with the time left`() {
        val list =
            unfinished(
                listOf(entry("old", 22 * 60_000L, playedAt = 1L), entry("new", 50 * 60_000L + 30_000L, playedAt = 2L)),
                mapOf("old" to "PLa", "new" to ""),
            )

        assertThat(list.map { it.track.videoId }).containsExactly("new", "old").inOrder()
        assertThat(list.map { it.minutesLeft }).containsExactly(10, 38).inOrder()
        assertThat(list.map { it.track.podcastId }).containsExactly(null, "PLa").inOrder()
        assertThat(list.all { it.track.isPodcastEpisode && it.track.duration == 3600 }).isTrue()
    }

    @Test
    fun `finished, unstarted and unmeasured episodes are left out`() {
        val list = unfinished(listOf(entry("done", hour * 9 / 10), entry("fresh", 0L), entry("unknown", 5_000L, duration = 0L)), emptyMap())

        assertThat(list).isEmpty()
    }
}
