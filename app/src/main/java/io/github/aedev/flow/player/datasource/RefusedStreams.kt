package io.github.aedev.flow.player.datasource

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.error.StreamDenialKind
import io.github.aedev.flow.player.stream.ClientGateTracker
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
import io.github.aedev.flow.player.stream.TizenStreamResolver

/** One player's [RefusedStreamSwapper], and how a refused stream's replacement is looked up. */
@UnstableApi
internal class RefusedStreams {
    private val swapper =
        RefusedStreamSwapper(
            table = StreamSwapTable(),
            reportDenied = ClientGateTracker::reportDenied,
            resolve = ::resolveReplacement,
        )

    /** Records which video [urls] belong to, so a refusal of one of them can be served from a replacement. */
    fun register(
        videoId: String,
        urls: Collection<String?>,
    ) = swapper.register(videoId, urls)

    fun swappingIn(upstream: DataSource.Factory): DataSource.Factory =
        RefusedStreamRetryDataSource.Factory(
            ResolvingDataSource.Factory(upstream, swapper::resolveDataSpec),
            swapper::onRefused,
        )

    // A walled visitor's app clients and token-backed web clients all stop at the same minute, so a
    // wall goes to TV_TIZEN; an expired URL only needs the same ladder to mint it again.
    private suspend fun resolveReplacement(
        videoId: String,
        kind: StreamDenialKind,
    ): List<PlayerResponse.StreamingData.Format>? {
        InnerTubeVideoStreamExtractor.forgetReusable(videoId)
        val result =
            when (kind) {
                StreamDenialKind.URL_EXPIRED -> InnerTubeVideoStreamExtractor.extract(videoId)
                else -> TizenStreamResolver.resolve(videoId)
            } ?: return null
        return result.videoFormats + result.audioFormats
    }
}
