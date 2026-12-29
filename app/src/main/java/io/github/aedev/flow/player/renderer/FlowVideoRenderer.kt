package io.github.aedev.flow.player.renderer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class)
internal class FlowVideoRenderer(
    builder: Builder,
    private val speedHold: SpeedHold,
    private val videoDelay: VideoDelay,
) : MediaCodecVideoRenderer(builder) {
    private var delayMs: AtomicInteger? = null
    private var delayObserver: Job? = null

    override fun onStarted() {
        super.onStarted()
        // A cancelled observer may still finish an emission. Never share its value with the next start.
        val current = AtomicInteger()
        delayMs = current
        delayObserver = videoDelay.observe(current::set)
    }

    override fun onStopped() {
        delayObserver?.cancel()
        delayObserver = null
        delayMs = null
        super.onStopped()
    }

    override fun render(
        positionUs: Long,
        elapsedRealtimeUs: Long,
    ) {
        super.render(videoRenderPositionUs(positionUs, delayMs?.get() ?: 0, playbackSpeed), elapsedRealtimeUs)
    }

    override fun getCodecOperatingRateV23(
        targetPlaybackSpeed: Float,
        format: Format,
        streamFormats: Array<Format>,
    ): Float = super.getCodecOperatingRateV23(speedHold.rateSpeed(targetPlaybackSpeed), format, streamFormats)
}
