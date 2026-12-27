package io.github.aedev.flow.data.music.artwork

import android.os.SystemClock
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.shorts.ShortsDashManifest
import io.github.aedev.flow.data.shorts.selectShortVideoFormat
import io.github.aedev.flow.innertube.MusicVideoFacts
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
import io.github.aedev.flow.player.stream.PlaybackLoadResolver
import io.github.aedev.flow.player.stream.durationMs
import io.github.aedev.flow.player.stream.playableVideoFormats
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import javax.inject.Inject
import javax.inject.Singleton

/** A music video's one playable stream, as the main player's extraction resolved it. */
internal data class MusicVideoStream(
    val url: String,
    val dashManifest: String?,
    val durationMs: Long,
)

/**
 * A song's official music video as its motion artwork, for songs the artwork service has no loop
 * for. A signed-in YouTube Music pairs a song with its video in the song's own `/next` answer; an
 * anonymous one never does, so without a session, or when that answer has no pairing, the video is
 * looked for with up to three video searches and taken only when it is the song's own official video. When
 * none is, the podcast episodes those searches listed under the song's name are asked about, since labels
 * put their official videos in podcasts too. The
 * pairing, found or not, is kept for the session. The video plays muted and apart from the song, as
 * a few short clips or whole, from one stream with a direct URL no taller than the chosen quality; a
 * video that only plays over SABR is skipped. Its URLs expire, so a resolved stream is reused for a
 * while only.
 */
@Singleton
class MusicVideoArtwork internal constructor(
    private val signedIn: () -> Boolean,
    private val fetchNext: suspend (String) -> JsonElement,
    private val searchVideos: suspend (String) -> List<SongItem>,
    private val videoFacts: suspend (videoId: String) -> MusicVideoFacts,
    private val resolveStream: suspend (videoId: String, maxHeight: Int) -> MusicVideoStream?,
    private val now: () -> Long,
) {
    @Inject
    constructor(preferences: PlayerPreferences) : this(
        // YouTube Music's watch request is never sent as the account, and an anonymous answer carries no pairing.
        signedIn = { false },
        fetchNext = { songId -> withContext(PerformanceDispatcher.networkIO) { YouTube.musicNextJson(songId).getOrThrow() } },
        searchVideos = { query ->
            withContext(PerformanceDispatcher.networkIO) {
                YouTube
                    .search(query, YouTube.SearchFilter.FILTER_VIDEO)
                    .getOrThrow()
                    .items
                    .filterIsInstance<SongItem>()
            }
        },
        videoFacts = { videoId -> withContext(PerformanceDispatcher.networkIO) { YouTube.musicVideoFacts(videoId).getOrThrow() } },
        resolveStream = { videoId, maxHeight -> resolve(videoId, maxHeight, preferences.videoCodecPriority.first()) },
        now = SystemClock::elapsedRealtime,
    )

    private class Pairing(
        val videoId: String?,
        val atMs: Long,
    )

    private class Resolved(
        val stream: MusicVideoStream?,
        val atMs: Long,
    )

    private data class StreamKey(
        val videoId: String,
        val maxHeight: Int,
    )

    private val lock = Mutex()
    private val pairings = HashMap<String, Pairing>()
    private val streams = HashMap<StreamKey, Resolved>()

    /** The videos listeners picked themselves, by song, apart from [pairings] so a song set back to its own video finds it. */
    private val picked = HashMap<String, String>()

    /**
     * [track]'s music video, or the [pickedVideoId] a listener chose for it, as [options] ask, or null when it has no official video or none that plays here. Throws
     * when no lookup could answer.
     */
    internal suspend fun loopFor(
        track: MusicTrack,
        options: MusicVideoArtworkOptions = MusicVideoArtworkOptions(),
        pickedVideoId: String? = null,
    ): AnimatedLoop? =
        lock.withLock {
            if (pickedVideoId != null) picked[track.videoId] = pickedVideoId else picked.remove(track.videoId)
            val videoId = pickedVideoId ?: pairedVideo(track) ?: return@withLock null
            val key = StreamKey(videoId, options.quality.maxHeight)
            val kept = streams[key]?.takeIf { now() - it.atMs < if (it.stream != null) STREAM_REUSE_MS else NO_STREAM_REUSE_MS }
            val stream =
                if (kept !=
                    null
                ) {
                    kept.stream
                } else {
                    resolveStream(videoId, key.maxHeight).also { streams[key] = Resolved(it, now()) }
                }
            stream?.let {
                val clips = if (options.length == MusicVideoArtworkLength.FULL_VIDEO) emptyList() else MusicVideoClips.plan(it.durationMs)
                AnimatedLoop.musicVideo(MusicVideoLoop(videoId, it.url, it.dashManifest, clips))
            }
        }

    /** Drops the streams resolved for [songId]'s video, whose URL no longer plays, so the next ask resolves it again. */
    internal suspend fun forgetStream(songId: String) {
        lock.withLock { (picked[songId] ?: pairings[songId]?.videoId)?.let(::dropStreams) }
    }

    /** Drops everything kept for [songId], so its pairing is asked about again. */
    internal suspend fun forget(songId: String) {
        lock.withLock {
            picked.remove(songId)?.let(::dropStreams)
            pairings.remove(songId)?.videoId?.let(::dropStreams)
        }
    }

    private fun dropStreams(videoId: String) {
        streams.keys.removeAll { it.videoId == videoId }
    }

    private suspend fun pairedVideo(track: MusicTrack): String? {
        val songId = track.videoId
        pairings[songId]
            ?.takeIf { now() - it.atMs < if (it.videoId != null) FOUND_TTL_MS else MISSING_TTL_MS }
            ?.let { return it.videoId }
        var pairingFailed = false
        if (signedIn()) {
            val paired =
                try {
                    MusicVideoCounterpart.officialVideoFor(fetchNext(songId), songId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    pairingFailed = true
                    null
                }
            if (paired != null) return keep(songId, paired)
        }
        val found = searchedVideo(track)
        // A miss is kept only when every lookup answered: the pairing might yet have one.
        if (found == null && pairingFailed) return null
        return keep(songId, found)
    }

    private suspend fun searchedVideo(track: MusicTrack): String? {
        val episodes = LinkedHashSet<String>()
        for (search in AnimatedArtworkLookup.videoSearches(track)) {
            val rows = searchVideos(search)
            MusicVideoMatch.officialVideo(track, rows)?.let { return it }
            episodes += MusicVideoMatch.episodes(track, rows)
        }
        return episodes.take(MAX_EPISODES_ASKED).firstOrNull { MusicVideoMatch.confirms(track, videoFacts(it)) }
    }

    private fun keep(
        songId: String,
        videoId: String?,
    ): String? {
        pairings[songId] = Pairing(videoId, now())
        if (pairings.size > MAX_PAIRINGS) pairings.entries.minByOrNull { it.value.atMs }?.let { pairings.remove(it.key) }
        return videoId
    }

    private companion object {
        const val MAX_PAIRINGS = 500
        const val MAX_EPISODES_ASKED = 3
        const val FOUND_TTL_MS = 24L * 60 * 60 * 1000
        const val MISSING_TTL_MS = 6L * 60 * 60 * 1000

        /** Well inside the few hours a stream URL lasts, like a feed preview's. */
        const val STREAM_REUSE_MS = 30L * 60 * 1000

        // A client that failed for a moment also leaves no stream, so that answer is asked again sooner.
        const val NO_STREAM_REUSE_MS = 5L * 60 * 1000

        suspend fun resolve(
            videoId: String,
            maxHeight: Int,
            codecPriority: String,
        ): MusicVideoStream? {
            val result =
                withTimeoutOrNull(PlaybackLoadResolver.INNERTUBE_TIMEOUT_MS) {
                    InnerTubeVideoStreamExtractor.extract(videoId, sabrPlayable = false)
                } ?: return null
            if (result.isLive) return null
            val format = selectShortVideoFormat(result.playableVideoFormats(), maxHeight, codecPriority) ?: return null
            val url = format.url ?: return null
            val durationMs = result.durationMs() ?: 0L
            return MusicVideoStream(url, ShortsDashManifest.forVideo(format, url, durationMs), durationMs)
        }
    }
}
