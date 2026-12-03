package io.github.aedev.flow.player.audio

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi

/**
 * Passes on only the first end of stream after each flush or reset.
 *
 * Media3 1.11's pipeline queues end of stream on a processor again on every pass while the one
 * before it has ended, and `Sonic.queueEndOfStream` emits another frame each time at a pitch other
 * than 1, so a drain after a pitch change never ends (#2586).
 */
@UnstableApi
class SingleEndOfStreamAudioProcessor(
    private val delegate: AudioProcessor,
) : AudioProcessor by delegate {
    private var endOfStreamQueued = false

    override fun queueEndOfStream() {
        if (endOfStreamQueued) return
        endOfStreamQueued = true
        delegate.queueEndOfStream()
    }

    override fun flush() {
        endOfStreamQueued = false
        delegate.flush()
    }

    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
        endOfStreamQueued = false
        delegate.flush(streamMetadata)
    }

    override fun reset() {
        endOfStreamQueued = false
        delegate.reset()
    }

    override fun getDurationAfterProcessorApplied(durationUs: Long): Long = delegate.getDurationAfterProcessorApplied(durationUs)
}
