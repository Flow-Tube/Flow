package io.github.aedev.flow.player.buffer

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Wraps a video source so its periods keep played media under [RamBufferManager]'s retention policy;
 * see [RetainingMediaPeriod]. Every other call reaches the wrapped source unchanged.
 */
@UnstableApi
class RetainingMediaSource(
    mediaSource: MediaSource,
    private val manager: RamBufferManager,
) : WrappingMediaSource(mediaSource) {
    @Volatile private var durationUs: Long? = null

    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        durationUs =
            if (newTimeline.windowCount > 0) {
                newTimeline.getWindow(0, Timeline.Window()).durationUs.takeIf { it != C.TIME_UNSET }
            } else {
                null
            }
        super.onChildSourceInfoRefreshed(newTimeline)
    }

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod = RetainingMediaPeriod(super.createPeriod(id, allocator, startPositionUs), manager) { durationUs }

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        super.releasePeriod((mediaPeriod as RetainingMediaPeriod).inner)
    }
}
