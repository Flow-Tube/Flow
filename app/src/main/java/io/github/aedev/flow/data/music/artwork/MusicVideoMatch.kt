package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import kotlin.math.abs

/**
 * Picks a song's official music video out of a YouTube Music video search. YouTube Music lists an
 * official video under the song's own title, so a row counts only when it is official, names the same
 * song by any artist the song credits, is no other take of it (a live, remix, lyric or slowed one)
 * unless the song itself is, and is not much shorter than the song, as a teaser would be. A film song
 * credits its composer first while its video credits the singers, so one shared name is enough (#2968).
 */
internal object MusicVideoMatch {
    private const val MIN_LENGTH_SHARE = 0.75
    private const val ROWS_READ = 20

    private val OTHER_TAKE =
        Regex(
            """\b(remix|mix|live|acoustic|unplugged|slowed|reverb|sped up|nightcore|lyrics?|karaoke|instrumental|cover|extended|edit|session|performance|visualizer|teaser|trailer|reaction|dance|choreography|demo|lofi|lo-fi|flip|synthwave|phonk|mashup)\b""",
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
            .filter { row ->
                row.id != track.videoId &&
                    row.musicVideoType == MUSIC_VIDEO_TYPE_OMV &&
                    AnimatedArtworkLookup.sharesArtist(track, row.title, row.artists.map { it.name }) &&
                    songTakes.containsAll(takes(row.title)) &&
                    longEnough(track, row)
            }.minByOrNull { row -> lengthGap(track, row) }
            ?.id
    }

    /** Of several official videos the one as long as the song wins; with no lengths to compare, YouTube's order stands. */
    private fun lengthGap(
        track: MusicTrack,
        row: SongItem,
    ): Int {
        val video = row.duration ?: return Int.MAX_VALUE
        return if (track.duration > 0) abs(video - track.duration) else 0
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
