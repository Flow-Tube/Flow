package io.github.aedev.flow.player.renderer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer

/** Media3's video renderer, except that a held speed boost leaves the decoder's operating rate alone; see [SpeedHold]. */
@OptIn(UnstableApi::class)
internal class FlowVideoRenderer(
    builder: Builder,
    private val speedHold: SpeedHold,
) : MediaCodecVideoRenderer(builder) {
    override fun getCodecOperatingRateV23(
        targetPlaybackSpeed: Float,
        format: Format,
        streamFormats: Array<Format>,
    ): Float = super.getCodecOperatingRateV23(speedHold.rateSpeed(targetPlaybackSpeed), format, streamFormats)
}
