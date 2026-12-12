package io.github.aedev.flow.player.buffer

import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * The video player's load control in RAM buffering mode.
 *
 * Loading follows [RamBufferPolicy.decideLoading]: fill to the forward target, pause, and refill
 * only once the forward buffer is down to the refill threshold. Start thresholds, preloading of the
 * next item and the allocator's lifecycle stay with the stock [DefaultLoadControl] the player would
 * otherwise use, built on the same allocator.
 *
 * Media3 reads the back buffer once, when the player is built, so this reports [BACK_BUFFER_CEILING_US]
 * and lets [RetainingMediaPeriod] decide, tick by tick, how much of that ceiling is actually kept.
 */
@UnstableApi
class RamBufferLoadControl(
    private val delegate: DefaultLoadControl,
    private val manager: RamBufferManager,
) : LoadControl {
    // Only ever touched on the playback thread, which is the only caller of these methods.
    private var refilling = true

    override fun onPrepared(playerId: PlayerId) {
        refilling = true
        delegate.onPrepared(playerId)
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) {
        delegate.onTracksSelected(parameters, trackGroups, trackSelections)
        // The stock control sets the allocator's target from its own build-time value; the plan's wins.
        manager.applyAllocatorTarget()
    }

    override fun onStopped(playerId: PlayerId) {
        refilling = true
        delegate.onStopped(playerId)
    }

    override fun onReleased(playerId: PlayerId) {
        refilling = true
        delegate.onReleased(playerId)
    }

    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = BACK_BUFFER_CEILING_US

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = true

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val plan = manager.plan() ?: return delegate.shouldContinueLoading(parameters)
        val decision =
            RamBufferPolicy.decideLoading(
                plan = plan,
                refilling = refilling,
                forwardUs = parameters.bufferedDurationUs,
                allocatedBytes = manager.allocatedBytes(),
                playbackSpeed = parameters.playbackSpeed,
                pressure = manager.pressure(),
            )
        refilling = decision.refilling
        manager.recordLoading(parameters.bufferedDurationUs, decision)
        return decision.load
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean = delegate.shouldStartPlayback(parameters)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    companion object {
        /**
         * The back buffer the player is built with: longer than any video, so only the retention
         * policy ever discards played media. Six hours.
         */
        const val BACK_BUFFER_CEILING_US = 6L * 60 * 60 * 1_000_000
    }
}
