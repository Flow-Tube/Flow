package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.MusicVideoFacts
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import kotlin.math.abs

/**
 * Picks a song's official music video out of a YouTube Music video search. YouTube Music lists an
 * official video under the song's own title, so a row counts only when it is official, names the same
 * song by any artist the song credits, is no other take of it (a live, remix, lyric or slowed one)
 * unless the song itself is, and is not much shorter than the song, as a teaser would be. A film song
 * credits its composer first while its video credits the singers, so one shared name is enough (#2968).
 * Labels also put official videos in podcasts, and a search then lists them as episodes with no type or
 * length of their own, so those are only [episodes] to ask about, not matches.
 */
internal object MusicVideoMatch {
    /** A film's video is often cut to about three quarters of the song. */
    private const val MIN_LENGTH_SHARE = 0.7
    private const val ROWS_READ = 20

    private val OTHER_TAKE =
        Regex(
            """\b(remix|mix|live|acoustic|unplugged|slowed|reverb|sped up|nightcore|lyrics?|karaoke|instrumental|cover|extended|edit|session|performance|visualizer|teaser|trailer|reaction|dance|choreography|demo|lofi|lo-fi|flip|synthwave|phonk|mashup)\b""",
            RegexOption.IGNORE_CASE,
        )

    fun officialVideo(
        track: MusicTrack,
        rows: List<SongItem>,
    ): String? =
        sameSong(track, rows)
            .filter { it.musicVideoType == MUSIC_VIDEO_TYPE_OMV && longEnough(track, it.duration) }
            .minByOrNull { row -> lengthGap(track, row) }
            ?.id

    /** The podcast episodes in [rows] that name [track], in YouTube's order; [confirms] tells whether one is its video. */
    fun episodes(
        track: MusicTrack,
        rows: List<SongItem>,
    ): List<String> = sameSong(track, rows).filter { it.isPodcastEpisode }.map { it.id }.toList()

    fun confirms(
        track: MusicTrack,
        facts: MusicVideoFacts,
    ): Boolean = facts.type == MUSIC_VIDEO_TYPE_OMV && longEnough(track, facts.seconds)

    private fun sameSong(
        track: MusicTrack,
        rows: List<SongItem>,
    ): Sequence<SongItem> {
        val songTakes = takes(track.title)
        return rows
            .asSequence()
            .take(ROWS_READ)
            .filter { row ->
                row.id != track.videoId &&
                    AnimatedArtworkLookup.sharesArtist(track, row.title, row.artists.map { it.name }) &&
                    songTakes.containsAll(takes(row.title))
            }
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
        videoSeconds: Int?,
    ): Boolean = videoSeconds == null || track.duration <= 0 || videoSeconds >= track.duration * MIN_LENGTH_SHARE
}
