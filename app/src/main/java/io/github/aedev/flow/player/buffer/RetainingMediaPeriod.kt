package io.github.aedev.flow.player.buffer

import androidx.media3.common.C
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.trackselection.ExoTrackSelection

/**
 * Forwards everything to [inner] except how much played media is discarded.
 *
 * The player asks to discard up to `position - RamBufferLoadControl.BACK_BUFFER_CEILING_US`, which
 * keeps everything; this recovers the playback position from that and discards only up to what
 * [RamBufferPolicy.retention] allows. Discarding releases whole allocations back to the player's
 * allocator, whose pool hands them straight to the next forward load: that is the buffer donation.
 * Nothing else is freed here; sample queues, decoders and renderers keep managing their own memory.
 */
@UnstableApi
internal class RetainingMediaPeriod(
    val inner: MediaPeriod,
    private val manager: RamBufferManager,
    private val durationUs: () -> Long?,
) : MediaPeriod,
    MediaPeriod.Callback {
    private var callback: MediaPeriod.Callback? = null

    // Period time of the earliest media this period may still hold; playback thread only.
    private var retainedStartUs = 0L

    override fun prepare(
        callback: MediaPeriod.Callback,
        positionUs: Long,
    ) {
        this.callback = callback
        retainedStartUs = positionUs
        inner.prepare(this, positionUs)
    }

    override fun onPrepared(mediaPeriod: MediaPeriod) {
        callback?.onPrepared(this)
    }

    override fun onContinueLoadingRequested(source: MediaPeriod) {
        callback?.onContinueLoadingRequested(this)
    }

    override fun discardBuffer(
        positionUs: Long,
        toKeyframe: Boolean,
    ) {
        val playbackUs = positionUs + RamBufferLoadControl.BACK_BUFFER_CEILING_US
        val plan = manager.plan()
        if (plan == null) {
            // No plan means the player is being torn down; keep nothing rather than everything.
            inner.discardBuffer(playbackUs, toKeyframe)
            return
        }
        val allocatedBefore = manager.allocatedBytes()
        val decision =
            RamBufferPolicy.retention(
                plan = plan,
                playbackPositionUs = playbackUs,
                retainedStartUs = retainedStartUs,
                forwardUs = manager.forwardUs(),
                allocatedBytes = allocatedBefore,
                pressure = manager.pressure(),
            )
        retainedStartUs = decision.retainFromUs
        inner.discardBuffer(decision.retainFromUs, toKeyframe)
        manager.recordRetention(
            playbackPositionUs = playbackUs,
            retainedStartUs = decision.retainFromUs,
            periodDurationUs = durationUs(),
            releasedBytes = allocatedBefore - manager.allocatedBytes(),
            reclaimed = decision.reclaimed,
        )
    }

    override fun seekToUs(positionUs: Long): Long {
        val bufferedUs = inner.bufferedPositionUs
        val resultUs = inner.seekToUs(positionUs)
        // Media3 keeps its samples when a seek lands inside them and drops them otherwise.
        val insideRetained = positionUs >= retainedStartUs && (bufferedUs == C.TIME_END_OF_SOURCE || positionUs <= bufferedUs)
        if (!insideRetained) retainedStartUs = resultUs
        return resultUs
    }

    override fun maybeThrowPrepareError() = inner.maybeThrowPrepareError()

    override fun getTrackGroups() = inner.trackGroups

    override fun getStreamKeys(trackSelections: List<ExoTrackSelection>): List<StreamKey> = inner.getStreamKeys(trackSelections)

    override fun selectTracks(
        selections: Array<out ExoTrackSelection?>,
        mayRetainStreamFlags: BooleanArray,
        streams: Array<SampleStream?>,
        streamResetFlags: BooleanArray,
        positionUs: Long,
    ): Long = inner.selectTracks(selections, mayRetainStreamFlags, streams, streamResetFlags, positionUs)

    override fun readDiscontinuity(): Long = inner.readDiscontinuity()

    override fun setUsesStreamPrerollFlags() = inner.setUsesStreamPrerollFlags()

    override fun getAdjustedSeekPositionUs(
        positionUs: Long,
        seekParameters: SeekParameters,
    ): Long = inner.getAdjustedSeekPositionUs(positionUs, seekParameters)

    override fun getBufferedPositionUs(): Long = inner.bufferedPositionUs

    override fun getNextLoadPositionUs(): Long = inner.nextLoadPositionUs

    override fun continueLoading(loadingInfo: LoadingInfo): Boolean = inner.continueLoading(loadingInfo)

    override fun isLoading(): Boolean = inner.isLoading

    override fun reevaluateBuffer(positionUs: Long) = inner.reevaluateBuffer(positionUs)

    override fun setEndPositionUs(endPositionUs: Long): Long = inner.setEndPositionUs(endPositionUs)
}
