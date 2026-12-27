package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.musicArtistKey
import io.github.aedev.flow.data.music.model.musicBaseTitle
import io.github.aedev.flow.data.music.model.musicRecordingKey
import io.github.aedev.flow.data.music.model.musicTitleKey
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import kotlinx.serialization.Serializable

/** What the artwork service answers: the matched song and, when its album has one, the loop. */
@Serializable
internal data class ArtworkAnswer(
    val name: String? = null,
    val artist: String? = null,
    val animated: String? = null,
    val animatedVertical: String? = null,
    val albumId: String? = null,
) {
    /** The loops in this answer, or null when its album has none. */
    fun loop(): AnimatedLoop? = AnimatedLoop(animated, animatedVertical).takeIf { it.square != null || it.tall != null }
}

/** What the artwork service answers for a Canvas: the Spotify song it matched and, when it has one, the video. */
@Serializable
internal data class CanvasAnswer(
    val trackId: String? = null,
    val videoUrl: String? = null,
    val error: String? = null,
) {
    /** The service found the song on Spotify, whether or not it has a Canvas. */
    val matched: Boolean get() = trackId != null

    fun loop(): AnimatedLoop? = videoUrl?.takeIf { it.startsWith(CANVAS_SCHEME) }?.let(AnimatedLoop::canvas)
}

private const val CANVAS_SCHEME = "https://"

/** What Apple's public catalogue search answers: the songs found and the release each is on. */
@Serializable
internal data class CatalogSearch(
    val results: List<CatalogSong> = emptyList(),
)

@Serializable
internal data class CatalogSong(
    val trackName: String? = null,
    val artistName: String? = null,
    val collectionId: Long? = null,
    val collectionName: String? = null,
    val collectionArtistName: String? = null,
    val trackCount: Int = 0,
    val releaseDate: String? = null,
    val artworkUrl100: String? = null,
)

/**
 * An album's loops: the square one, and the 3:4 one cut for a tall screen. Either can be missing. A
 * Canvas is one portrait MP4 that plays in every space, cropped to it, and so are a music video's clips.
 */
internal data class AnimatedLoop(
    val square: String?,
    val tall: String?,
    val isCanvas: Boolean = false,
    val musicVideo: MusicVideoLoop? = null,
) {
    /** The loop for the space it plays in. A tall space takes the square loop when it is all there is. */
    fun urlFor(tallSpace: Boolean): String? = if (tallSpace) tall ?: square else square

    companion object {
        fun canvas(url: String) = AnimatedLoop(square = url, tall = url, isCanvas = true)

        fun musicVideo(loop: MusicVideoLoop) = AnimatedLoop(square = loop.url, tall = loop.url, musicVideo = loop)
    }
}

/** One loop to play: an Apple loop is an HLS playlist, a Canvas a single MP4, a music video its clips. */
internal data class LoopVideo(
    val url: String,
    val isCanvas: Boolean,
    val musicVideo: MusicVideoLoop? = null,
) {
    /** A Canvas or a music video comes in one size, which no quality setting picks from. */
    val hasOneSize: Boolean get() = isCanvas || musicVideo != null
}

/** A loop and the song it was looked up for, so it can never show on another song. */
internal class LoadedLoop(
    private val videoId: String,
    private val loop: AnimatedLoop,
) {
    val isMusicVideo: Boolean get() = loop.musicVideo != null

    fun videoFor(
        currentVideoId: String?,
        tallSpace: Boolean,
    ): LoopVideo? =
        loop
            .urlFor(tallSpace)
            ?.takeIf { videoId == currentVideoId }
            ?.let { LoopVideo(it, loop.isCanvas, loop.musicVideo) }
}

/**
 * How a song is asked for and how an answer is trusted. A loop belongs to an album, so the songs
 * of one album share a single lookup, and an answer counts only when it names the same song by the
 * same artist: a near miss would put another record's artwork on this one.
 */
internal object AnimatedArtworkLookup {
    data class Query(
        val title: String,
        val artist: String,
    )

    /** [track] without the "Unknown Album" that search rows with no album carry, so it isn't asked about as an album. */
    fun withKnownAlbum(track: MusicTrack): MusicTrack =
        if (track.album.equals(UNKNOWN_ALBUM, ignoreCase = true)) track.copy(album = "") else track

    /** Recommendations and search rows name every artist in one string, so its first name stands for the row. */
    fun artist(track: MusicTrack): String = credited(track).first()

    private fun credited(track: MusicTrack): List<String> =
        track.artists
            .map { it.name }
            .ifEmpty {
                track.artist
                    .split(ARTIST_SEPARATOR)
                    .map(String::trim)
                    .filter(String::isNotEmpty)
            }.ifEmpty { listOf(track.artist) }

    /** The song as titled, then without brackets or featured artists, each asked for once. */
    fun queries(track: MusicTrack): List<Query> {
        val artist = artist(track).removeSuffix(TOPIC_SUFFIX).trim()
        return listOf(track.title, musicBaseTitle(track.title))
            .filter(String::isNotBlank)
            .distinct()
            .map { Query(it, artist) }
    }

    fun key(track: MusicTrack): String {
        val release = track.album.takeIf(String::isNotBlank) ?: track.title
        return "${musicArtistKey(artist(track))}|${musicTitleKey(release)}"
    }

    /** A Canvas belongs to one recording, so a remix or other version of the song is kept apart from it (#2816). */
    fun canvasKey(track: MusicTrack): String = "$CANVAS_KEY_PREFIX${musicArtistKey(artist(track))}|${musicRecordingKey(track.title)}"

    /** The song as it shows here: the service does its own matching, and a full title keeps a remix from matching the original. */
    fun canvasParams(track: MusicTrack): Map<String, String> =
        buildMap {
            put("s", track.title)
            put("a", artist(track).removeSuffix(TOPIC_SUFFIX).trim())
            track.album.takeIf(String::isNotBlank)?.let { put("al", it) }
            track.duration.takeIf { it > 0 }?.let { put("d", it.toString()) }
        }

    /** [row] under the words a listener typed, keeping its length, which the Canvas service matches on. */
    fun asSearched(
        row: MusicTrack,
        words: ArtworkWords,
    ): MusicTrack = row.copy(title = words.title, artist = words.artist, artists = emptyList(), album = words.album)

    /** A release is one entry whoever picked it; searched words answer for the song's length too. */
    fun pickKey(
        row: MusicTrack,
        pick: ArtworkPick,
    ): String {
        val words = pick.words ?: return "$PICK_KEY_PREFIX${pick.id}"
        return "$PICK_KEY_PREFIX${words.artist}/${words.title}/${words.album}/${row.duration}"
    }

    fun accepts(
        track: MusicTrack,
        answer: ArtworkAnswer,
    ): Boolean {
        val name = answer.name ?: return false
        val artist = answer.artist ?: return false
        val artists = credited(track)
        return musicTitleKey(name, artists) == musicTitleKey(track.title, artists) &&
            musicArtistKey(artist).contains(musicArtistKey(artist(track)))
    }

    /**
     * Whether [title] is the same song and [artists] name anyone [track] credits, whoever comes first. Film songs
     * often credit all their singers in one name, so names are compared one by one, and a singer can be credited
     * by the title alone, as in "(feat. Tulsi Kumar)" (#2968).
     */
    fun sharesArtist(
        track: MusicTrack,
        title: String,
        artists: List<String>,
    ): Boolean {
        val credited = credited(track)
        if (musicTitleKey(title, credited) != musicTitleKey(track.title, credited)) return false
        return (nameKeys(credited + featured(track.title)) intersect nameKeys(artists + featured(title))).isNotEmpty() ||
            accepts(track, ArtworkAnswer(title, artists.joinToString()))
    }

    private fun featured(title: String): List<String> = FEATURED.findAll(title).map { it.groupValues[1] }.toList()

    private fun nameKeys(artists: List<String>): Set<String> =
        artists
            .flatMap { it.split(ARTIST_SEPARATOR) }
            .map(::musicArtistKey)
            .filter(String::isNotBlank)
            .toSet()

    /**
     * What to search for, in turn, when looking for [track]'s video: with its artist, then with its
     * album, which finds a video under other credits, then by its title alone.
     */
    fun videoSearches(track: MusicTrack): List<String> {
        val title = musicBaseTitle(track.title)
        val album = musicBaseTitle(withKnownAlbum(track).album)
        return listOf(songSearch(track), "$title $album".trim(), title).distinct()
    }

    fun songSearch(track: MusicTrack): String = "${musicBaseTitle(track.title)} ${artist(track).removeSuffix(TOPIC_SUFFIX).trim()}"

    /**
     * [track] as the first real song row in [rows] that is the same song by the same artist. Video
     * rows are left out: only a song row's album is the one the song was released on.
     */
    fun albumVersion(
        track: MusicTrack,
        rows: List<SongItem>,
    ): MusicTrack? =
        songRow(track, rows) { it.album?.name?.isNotBlank() == true }?.let { row ->
            track.copy(title = row.title, album = row.album?.name.orEmpty(), duration = row.duration ?: 0)
        }

    /**
     * [track] with the length of the first real song row in [rows] that is the same song by the same artist,
     * and that row's album when [track] has none. Null when no row gives a length.
     */
    fun withLength(
        track: MusicTrack,
        rows: List<SongItem>,
    ): MusicTrack? =
        songRow(track, rows) { (it.duration ?: 0) > 0 }?.let { row ->
            track.copy(duration = row.duration ?: 0, album = track.album.ifBlank { row.album?.name.orEmpty() })
        }

    private fun songRow(
        track: MusicTrack,
        rows: List<SongItem>,
        usable: (SongItem) -> Boolean,
    ): SongItem? =
        rows.firstOrNull { row ->
            row.musicVideoType == MUSIC_VIDEO_TYPE_ATV &&
                usable(row) &&
                accepts(track, ArtworkAnswer(row.title, row.artists.joinToString { it.name }))
        }

    /**
     * The album ids worth asking about after [track]'s own album had no loop, best first. Only the
     * same song by the same artist counts, on a release named like the song or its album: a
     * compilation that happens to carry the song has its own artwork, which is worse than none.
     */
    fun otherReleases(
        track: MusicTrack,
        songs: List<CatalogSong>,
        asked: Set<String>,
    ): List<String> {
        val related = nameWords(track.album) + nameWords(track.title)
        val songIsAVersion = VERSION_RELEASE.containsMatchIn(track.title)
        return songs
            .asSequence()
            .filter { accepts(track, ArtworkAnswer(it.trackName, it.artistName)) }
            .filter { it.collectionId != null && it.collectionId.toString() !in asked }
            .filter { it.collectionArtistName?.equals(VARIOUS_ARTISTS, ignoreCase = true) != true }
            .filter { nameWords(it.collectionName.orEmpty()).any(related::contains) }
            .filter { songIsAVersion || !VERSION_RELEASE.containsMatchIn(it.collectionName.orEmpty()) }
            .distinctBy { it.collectionId }
            .sortedWith(compareBy({ it.collectionName.orEmpty().endsWith(SINGLE_SUFFIX) }, { -it.trackCount }))
            .map { it.collectionId.toString() }
            .take(MAX_OTHER_RELEASES)
            .toList()
    }

    private fun nameWords(name: String): Set<String> =
        musicTitleKey(name)
            .split(" ")
            .filter { it.length >= MIN_WORD_LENGTH && it !in COMMON_RELEASE_WORDS }
            .toSet()

    private const val TOPIC_SUFFIX = " - Topic"

    // Answers kept under the shorter title before #2816 may belong to another version, so they are never read.
    private const val CANVAS_KEY_PREFIX = "song-canvas:"

    private const val PICK_KEY_PREFIX = "pick:"

    private const val UNKNOWN_ALBUM = "Unknown Album"
    private val ARTIST_SEPARATOR = Regex("""\s*[,&]\s*""")
    private val FEATURED = Regex("""\b(?:feat\.?|ft\.?|featuring)\s+([^()\[\]]+)""", RegexOption.IGNORE_CASE)
    private const val VARIOUS_ARTISTS = "Various Artists"
    private const val SINGLE_SUFFIX = "- Single"
    private const val MAX_OTHER_RELEASES = 2
    private const val MIN_WORD_LENGTH = 2
    private val VERSION_RELEASE =
        Regex("""\b(remix|mix|lofi|lo-fi|flip|synthwave|instrumental|karaoke|slowed|reverb|sped up|nightcore)\b""", RegexOption.IGNORE_CASE)
    private val COMMON_RELEASE_WORDS =
        setOf(
            "the",
            "an",
            "of",
            "from",
            "ep",
            "single",
            "album",
            "deluxe",
            "edition",
            "version",
            "original",
            "motion",
            "picture",
            "soundtrack",
            "ost",
            "hindi",
            "tamil",
            "telugu",
            "songs",
            "hits",
            "best",
            "greatest",
            "music",
        )
}
