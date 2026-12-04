package io.github.aedev.flow.player.quality

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.NetworkTypeObserver
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.VideoQuality
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.config.VideoSizeCap
import io.github.aedev.flow.player.factory.BandwidthSeeds
import io.github.aedev.flow.player.sabr.integration.SabrUrlResolver
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.github.aedev.flow.player.stream.VideoCodecUtils
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.min

/**
 * The video a SABR session with no direct formats plays. Such a session has no adaptive track
 * selection behind it: it plays the one format it asks GVS for, so the pick follows the rules the
 * direct streams follow. A preferred quality takes the nearest height, and Auto takes the highest
 * the device decodes for Auto, its screen shows and the last measured bandwidth carries. Left alone,
 * the session asked for the top rendition, 2160p VP9 that a software decoder stalls on.
 */
internal object SabrSessionQuality {
    /** Of a measured throughput, the share a video stream may take; the rest is audio and headroom. */
    private const val BANDWIDTH_SHARE_PERCENT = 70L

    /**
     * Of [formats], the video formats at the one height the session should play.
     *
     * @param preferredHeight the preferred quality's height, 0 for Auto.
     * @param maxAutoHeight the highest quality Auto may take.
     * @param bandwidthBps the network's measured speed, 0 when unknown; Auto keeps its video within a share of it.
     * @param decodable whether Auto may take a format; when none passes, every format is a candidate.
     */
    fun allowed(
        formats: List<PlayerResponse.StreamingData.Format>,
        preferredHeight: Int,
        maxAutoHeight: Int,
        bandwidthBps: Long,
        decodable: (PlayerResponse.StreamingData.Format) -> Boolean,
    ): List<PlayerResponse.StreamingData.Format> {
        val candidates = formats.filter(decodable).ifEmpty { formats }
        val heights = candidates.map(::heightOf).distinct()
        if (heights.isEmpty()) return candidates
        val target =
            if (preferredHeight > 0) {
                heights.minWith(compareBy<Int> { abs(it - preferredHeight) }.thenBy { it })
            } else {
                val shown = heights.filter { it <= maxAutoHeight }.ifEmpty { listOf(heights.min()) }
                val budget = videoBudget(bandwidthBps)
                shown.filter { height -> candidates.any { heightOf(it) == height && bitrateOf(it) <= budget } }.maxOrNull()
                    ?: shown.min()
            }
        return candidates.filter { heightOf(it) == target }
    }

    /**
     * The format to fall back to from [currentItag] after playback stalled: the highest lower
     * rendition that fits a share of [throughputBps], the lowest when none does, and the next one
     * down when nothing was measured. Null when there is nothing lower. Keeps the codec when it can.
     */
    fun downshift(
        formats: List<PlayerResponse.StreamingData.Format>,
        currentItag: Int,
        throughputBps: Long,
        decodable: (PlayerResponse.StreamingData.Format) -> Boolean,
    ): PlayerResponse.StreamingData.Format? {
        val current = formats.firstOrNull { it.itag == currentItag } ?: return null
        val currentHeight = heightOf(current)
        val codec = VideoCodecUtils.codecKeyFromMimeType(current.mimeType)
        val lower = formats.filter { heightOf(it) < currentHeight }.filter(decodable)
        val pool = lower.filter { VideoCodecUtils.codecKeyFromMimeType(it.mimeType) == codec }.ifEmpty { lower }
        if (pool.isEmpty()) return null
        val byHeight = compareBy<PlayerResponse.StreamingData.Format>(::heightOf).thenBy(::bitrateOf)
        if (throughputBps <= 0) return pool.maxWith(byHeight)
        val budget = videoBudget(throughputBps)
        return pool.filter { bitrateOf(it) <= budget }.maxWithOrNull(byHeight) ?: pool.minWith(byHeight)
    }

    /** [result] with its session moved onto the video [allowed] picks; any other result as it is. */
    suspend fun extraction(
        context: Context,
        result: VideoExtractionResult,
        preferredQuality: VideoQuality,
        limitFrameRate: Boolean,
        preferredCodec: String?,
    ): VideoExtractionResult {
        if (!result.isSabrSessionOnly) return result
        val info = result.sabrInfo ?: return result
        val maxAutoHeight = autoHeightCap(context)
        val bandwidthBps = savedBandwidth(context)
        val moved =
            SabrUrlResolver.withAllowedVideo(info, result.playerResponse, { formats ->
                val pool = if (limitFrameRate) FrameRateLimit.formats(formats) else formats
                allowed(pool, preferredQuality.height, maxAutoHeight, bandwidthBps, ::decodableForAuto)
            }, preferredCodec)
        return result.copy(sabrInfo = SabrUrlResolver.withMp4Audio(moved, result.playerResponse))
    }

    private fun videoBudget(bandwidthBps: Long): Long {
        if (bandwidthBps <= 0) return Long.MAX_VALUE
        return bandwidthBps * BANDWIDTH_SHARE_PERCENT / 100
    }

    private fun bitrateOf(format: PlayerResponse.StreamingData.Format): Int = format.averageBitrate ?: format.bitrate

    private fun heightOf(format: PlayerResponse.StreamingData.Format): Int =
        VideoCodecUtils.qualityHeightFromFormat(format.qualityLabel, format.height ?: format.width ?: 0)

    @OptIn(UnstableApi::class)
    fun decodableForAuto(format: PlayerResponse.StreamingData.Format): Boolean =
        VideoDecoderSupport.offers(VideoCodecUtils.codecKeyFromMimeType(format.mimeType)) &&
            VideoDecoderSupport.canDecode(
                VideoCodecUtils.codecStringFromMimeType(format.mimeType),
                format.width ?: 0,
                format.height ?: 0,
                format.fps ?: 0,
            )

    /** The speed last measured on the network the device is on now, 0 when none is recent. */
    @OptIn(UnstableApi::class)
    private suspend fun savedBandwidth(context: Context): Long {
        val networkType = NetworkTypeObserver.getInstance(context).networkType
        val seeds = BandwidthSeeds.decode(PlayerPreferences(context).bandwidthSeeds.first())
        return BandwidthSeeds.fresh(seeds, System.currentTimeMillis())[networkType] ?: 0L
    }

    /** The screen's short side, within what the device is allowed to play at all. */
    @OptIn(UnstableApi::class)
    private fun autoHeightCap(context: Context): Int {
        val display = Util.getCurrentDisplayModeSize(context)
        val cap = VideoSizeCap.forDevice(context)
        return min(min(display.x, display.y), min(cap.maxWidth, cap.maxHeight))
    }
}
