package io.github.aedev.flow.data.music.podcast

import kotlinx.serialization.Serializable

/**
 * What Flow knows to be a podcast. Playlists and history rows carry no such mark, so the saved shows and the
 * episodes listened to are named here, and everything else about them stays where it is stored already.
 */
@Serializable
data class MusicPodcasts(
    val shows: Set<String> = emptySet(),
    /** Episode id to the playlist id of its show, blank when the show is not known. */
    val episodes: Map<String, String> = emptyMap(),
) {
    fun withShow(id: String): MusicPodcasts = copy(shows = shows + id)

    fun withoutShow(id: String): MusicPodcasts = copy(shows = shows - id)

    fun withEpisode(
        videoId: String,
        showId: String,
    ): MusicPodcasts {
        val known = episodes[videoId]
        if (known == showId || (known != null && showId.isBlank())) return this
        val kept = episodes.entries.drop((episodes.size + 1 - MAX_EPISODES).coerceAtLeast(0))
        return copy(episodes = kept.associate { it.key to it.value } + (videoId to showId))
    }

    fun withoutEpisode(videoId: String): MusicPodcasts = copy(episodes = episodes - videoId)

    companion object {
        const val MAX_EPISODES = 200
    }
}
