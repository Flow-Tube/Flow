package io.github.aedev.flow.data.video.downloader.resolve

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.VideoCodec
import io.github.aedev.flow.data.video.DefaultDownloadSelection
import io.github.aedev.flow.data.video.DownloadStreamPolicy
import io.github.aedev.flow.data.video.downloader.request.DownloadRequest
import io.github.aedev.flow.data.video.playsSmoothlyHere
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.audio.LoudnessGain
import io.github.aedev.flow.player.quality.VideoDecoderSupport
import io.github.aedev.flow.player.stream.AccountStreamLane
import io.github.aedev.flow.player.stream.AccountStreams
import io.github.aedev.flow.player.stream.CaptionFormat
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.github.aedev.flow.player.stream.ResolvedCaption
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** The streams one run of a download fetches. */
data class ResolvedStreams(
    val video: Format?,
    val audio: Format,
    val durationMs: Long,
    /** The video's caption tracks as WebVTT, from the same response, for the files kept beside it. */
    val captions: List<ResolvedCaption> = emptyList(),
    /** The chosen track was not on offer, so [audio] is another one. */
    val audioTrackSwapped: Boolean = false,
    /** The playback gain for [audio], saved with the download so it plays normalized offline. */
    val loudnessGainDb: Float? = null,
)

sealed interface ResolveOutcome {
    data class Resolved(
        val streams: ResolvedStreams,
    ) : ResolveOutcome

    /** Nothing downloadable: the video is gone, blocked, or offers no stream this request can use. */
    data object Unavailable : ResolveOutcome

    /** Only Opus audio exists, which the MP4 writer does not take. */
    data object NoCompatibleAudio : ResolveOutcome

    /** The response doesn't offer the track the user picked; not every client serves every dub. */
    data object AudioTrackMissing : ResolveOutcome
}

/**
 * Turns a [DownloadRequest] into streams with fresh URLs, through the same InnerTube client ladder
 * playback uses (coalesced with it, so a download of the video on screen costs no second request).
 */
@OptIn(UnstableApi::class)
@Singleton
class DownloadStreamResolver
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: PlayerPreferences,
        private val recent: RecentExtractions,
    ) {
        suspend fun resolve(
            request: DownloadRequest,
            avoidItags: Set<Int> = emptySet(),
            acceptOtherTrack: Boolean = false,
        ): ResolveOutcome {
            val result =
                songFromAccount(request, avoidItags)
                    ?: recent.take(request.videoId)
                    ?: InnerTubeVideoStreamExtractor.extract(request.videoId, audioOnly = request.wantsAudioOnly, sabrPlayable = false)
                    ?: return ResolveOutcome.Unavailable
            if (result.isLive) return ResolveOutcome.Unavailable
            VideoDecoderSupport.attach(context)
            VideoDecoderSupport.softwareAv1 = preferences.softwareAv1.first()
            val outcome = select(request, result, avoidItags, defaults(), acceptOtherTrack) { it.playsSmoothlyHere() }
            if (outcome !is ResolveOutcome.Resolved || request.wantsAudioOnly) return outcome
            return ResolveOutcome.Resolved(outcome.streams.copy(captions = captionsOf(request, result)))
        }

        /** The account's streams of a song wanted in High, when they hold a better AAC than anyone is offered. */
        private suspend fun songFromAccount(
            request: DownloadRequest,
            avoidItags: Set<Int>,
        ): VideoExtractionResult? {
            if (!AccountStreams.isReady() || !asksAccount(request, avoidItags, preferences.musicDownloadQuality.first())) return null
            return AccountStreams.ask(request.videoId)?.takeIf { result ->
                result.audioFormats.any { it.itag in AccountStreamLane.ACCOUNT_ITAGS && DownloadStreamPolicy.isAacFormat(it) }
            }
        }

        private suspend fun captionsOf(
            request: DownloadRequest,
            result: VideoExtractionResult,
        ): List<ResolvedCaption> {
            val translateTo =
                request.subtitle?.takeIf { it.translated }?.languageTag
                    ?: preferences.preferredSubtitleLanguage.first()
            return CaptionTrackResolver.resolve(result.playerResponse, format = CaptionFormat.VTT, translateTo = translateTo)
        }

        private suspend fun defaults(): SelectionDefaults =
            SelectionDefaults(
                height = preferences.defaultDownloadQuality.first().height,
                codec =
                    preferences.defaultDownloadCodec
                        .first()
                        .takeIf { it != VideoCodec.AUTO }
                        ?.codecKey,
                language = preferences.preferredAudioLanguage.first(),
                musicQuality = preferences.musicDownloadQuality.first(),
                videoAudioQuality = preferences.videoDownloadAudioQuality.first(),
            )

        internal data class SelectionDefaults(
            val height: Int,
            val codec: String?,
            val language: String?,
            val musicQuality: MusicAudioQuality = MusicAudioQuality.HIGH,
            val videoAudioQuality: MusicAudioQuality = MusicAudioQuality.HIGH,
        )

        internal companion object {
            fun asksAccount(
                request: DownloadRequest,
                avoidItags: Set<Int>,
                quality: MusicAudioQuality,
            ): Boolean =
                request.isMusic &&
                    request.audioItag == null &&
                    quality !in setOf(MusicAudioQuality.LOW, MusicAudioQuality.MEDIUM) &&
                    avoidItags.none { it in AccountStreamLane.ACCOUNT_ITAGS }

            /** The pure choice, separate from extraction so every rule is unit tested. */
            fun select(
                request: DownloadRequest,
                result: VideoExtractionResult,
                avoidItags: Set<Int>,
                defaults: SelectionDefaults,
                acceptOtherTrack: Boolean = false,
                sdk: Int = Build.VERSION.SDK_INT,
                playsSmoothly: (Format) -> Boolean = { true },
            ): ResolveOutcome {
                val audioFormats =
                    DownloadStreamPolicy
                        .buildDownloadAudioFormats(result.audioFormats)
                        .filterNot { it.itag in avoidItags }
                val language = request.audioLanguage ?: defaults.language
                val durationMs = result.durationMs()
                val quality = if (request.wantsAudioOnly) defaults.musicQuality else defaults.videoAudioQuality

                // Every dub of a video shares one itag (140 for AAC), so a picked track is found by its
                // track id first, or the itag alone lands on whichever dub sorts first (#1444).
                val trackFormats =
                    request.audioTrackId
                        ?.let { id -> audioFormats.filter { it.audioTrack?.id == id } }
                        .orEmpty()
                val trackSwapped = request.audioTrackId != null && trackFormats.isEmpty()
                if (trackSwapped && !acceptOtherTrack) return ResolveOutcome.AudioTrackMissing
                val itagPool = if (request.audioTrackId != null) trackFormats else audioFormats
                val audio =
                    request.audioItag
                        ?.let { itag -> itagPool.firstOrNull { it.itag == itag } }
                        ?.takeIf { DownloadStreamPolicy.isAacFormat(it) }
                        ?: DownloadStreamPolicy.pickAacAudio(trackFormats, language, quality)
                        ?: DownloadStreamPolicy.pickAacAudio(audioFormats, language, quality)
                        ?: return if (result.audioFormats.any { !it.url.isNullOrBlank() }) {
                            ResolveOutcome.NoCompatibleAudio
                        } else {
                            ResolveOutcome.Unavailable
                        }

                val gainDb =
                    LoudnessGain.gainDb(
                        result.playerResponse.playerConfig?.audioConfig,
                        audio.loudnessDb,
                        audio.trackAbsoluteLoudnessLkfs,
                    )
                if (request.wantsAudioOnly) {
                    return ResolveOutcome.Resolved(
                        ResolvedStreams(
                            video = null,
                            audio = audio,
                            durationMs = durationMs,
                            audioTrackSwapped = trackSwapped,
                            loudnessGainDb = gainDb,
                        ),
                    )
                }

                val videoFormats =
                    DownloadStreamPolicy
                        .buildDownloadVideoFormats(result.videoFormats, sdk)
                        .filterNot { it.itag in avoidItags }
                request.videoItag
                    ?.let { itag -> videoFormats.firstOrNull { it.itag == itag } }
                    ?.let {
                        return ResolveOutcome.Resolved(
                            ResolvedStreams(it, audio, durationMs, audioTrackSwapped = trackSwapped, loudnessGainDb = gainDb),
                        )
                    }

                // Left to choose, a download keeps to what this device plays smoothly, as playback's Auto does.
                val candidates = videoFormats.filter(playsSmoothly).ifEmpty { videoFormats }
                val height =
                    DefaultDownloadSelection.pickHeight(
                        candidates.map(DownloadStreamPolicy::videoHeight),
                        request.targetHeight ?: defaults.height,
                    ) ?: return ResolveOutcome.Unavailable
                val atHeight = candidates.filter { DownloadStreamPolicy.videoHeight(it) == height }
                val codec =
                    DefaultDownloadSelection
                        .rankCodecs(atHeight.map(DownloadStreamPolicy::videoCodecKey), request.videoCodec ?: defaults.codec, sdk)
                        .firstOrNull() ?: return ResolveOutcome.Unavailable
                val video = atHeight.first { DownloadStreamPolicy.videoCodecKey(it) == codec }
                return ResolveOutcome.Resolved(
                    ResolvedStreams(video, audio, durationMs, audioTrackSwapped = trackSwapped, loudnessGainDb = gainDb),
                )
            }

            private fun VideoExtractionResult.durationMs(): Long =
                (audioFormats + videoFormats).firstNotNullOfOrNull { it.approxDurationMs?.toLongOrNull() }
                    ?: playerResponse.videoDetails
                        ?.lengthSeconds
                        ?.toLongOrNull()
                        ?.times(1000L) ?: 0L
        }
    }
