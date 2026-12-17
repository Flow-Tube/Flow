package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV

/**
 * Picks a song's official music video out of a YouTube Music video search. YouTube Music lists an
 * official video under the song's own title and artist, so a row counts only when it is official,
 * names the same song by the same artist, is no other take of it (a live, remix, lyric or slowed
 * one) unless the song itself is, and is not much shorter than the song, as a teaser would be.
 */
internal object MusicVideoMatch {
    private const val MIN_LENGTH_SHARE = 0.75
    private const val ROWS_READ = 10

    private val OTHER_TAKE =
        Regex(
            """\b(remix|mix|live|acoustic|unplugged|slowed|reverb|sped up|nightcore|lyrics?|karaoke|instrumental|cover|extended|edit|session|performance|visualizer|teaser|trailer|reaction|dance|choreography|demo)\b""",
            RegexOption.IGNORE_CASE,
        )

    fun officialVideo(
        track: MusicTrack,
        rows: List<SongItem>,
    ): String? {
        val songTakes = takes(track.title)
        return rows
            .asSequence()
            .take(ROWS_READ)
            .firstOrNull { row ->
                row.id != track.videoId &&
                    row.musicVideoType == MUSIC_VIDEO_TYPE_OMV &&
                    AnimatedArtworkLookup.accepts(track, ArtworkAnswer(row.title, row.artists.joinToString { it.name })) &&
                    songTakes.containsAll(takes(row.title)) &&
                    longEnough(track, row)
            }?.id
    }

    private fun takes(title: String): Set<String> =
        OTHER_TAKE
            .findAll(title)
            .map { it.value.lowercase() }
            .toSet()

    private fun longEnough(
        track: MusicTrack,
        row: SongItem,
    ): Boolean {
        val video = row.duration ?: return true
        return track.duration <= 0 || video >= track.duration * MIN_LENGTH_SHARE
    }
}
