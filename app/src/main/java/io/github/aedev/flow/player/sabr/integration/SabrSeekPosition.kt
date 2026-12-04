package io.github.aedev.flow.player.sabr.integration

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.mkv.MatroskaExtractor

/**
 * How a seek reaches a SABR session. A SABR stream is one fragmented file with no index, so its
 * container reports it unseekable and ExoPlayer turns every seek into one to the start. Its
 * extractors are wrapped to report it seekable instead, with each seek point's byte position
 * carrying the target time in a range no real stream reaches: opened there, the SABR data source
 * asks the session for that time, and the fragments it sends next carry their own timestamps.
 */
@UnstableApi
internal object SabrSeekPosition {
    private const val SEEK_FLAG = 1L shl 62
    private const val STRIDE = 1L shl 32

    fun of(timeMs: Long): Long = SEEK_FLAG + timeMs.coerceAtLeast(0) * STRIDE

    /**
     * The time a load opened at [position] seeks to, or null for the start of the stream and for a
     * load resuming partway through one, which reopens at a byte offset past its seek point.
     */
    fun targetMs(position: Long): Long? {
        if (position < SEEK_FLAG) return null
        val offset = position - SEEK_FLAG
        return if (offset % STRIDE == 0L) offset / STRIDE else null
    }

    /**
     * The container extractors for a SABR stream of [durationUs]. Matroska does not seek to its
     * cues: they sit at a byte offset a live stream has already passed.
     */
    fun extractors(durationUs: Long): ExtractorsFactory {
        val containers = DefaultExtractorsFactory().setMatroskaExtractorFlags(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
        return object : ExtractorsFactory {
            override fun createExtractors(): Array<Extractor> =
                containers.createExtractors().map { Seekable(it, durationUs) }.toTypedArray()

            override fun createExtractors(
                uri: Uri,
                responseHeaders: Map<String, List<String>>,
            ): Array<Extractor> = containers.createExtractors(uri, responseHeaders).map { Seekable(it, durationUs) }.toTypedArray()
        }
    }

    private class Seekable(
        private val container: Extractor,
        private val durationUs: Long,
    ) : Extractor {
        override fun sniff(input: ExtractorInput): Boolean = container.sniff(input)

        override fun init(output: ExtractorOutput) {
            container.init(
                object : ExtractorOutput by output {
                    override fun seekMap(seekMap: SeekMap) {
                        output.seekMap(SessionSeekMap(seekMap.durationUs.takeIf { it != C.TIME_UNSET } ?: durationUs))
                    }
                },
            )
        }

        override fun read(
            input: ExtractorInput,
            seekPosition: PositionHolder,
        ): Int = container.read(input, seekPosition)

        override fun seek(
            position: Long,
            timeUs: Long,
        ) = container.seek(position, timeUs)

        override fun release() = container.release()

        override fun getUnderlyingImplementation(): Extractor = container.underlyingImplementation
    }

    private class SessionSeekMap(
        private val durationUs: Long,
    ) : SeekMap {
        override fun isSeekable(): Boolean = true

        override fun getDurationUs(): Long = durationUs

        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints = SeekMap.SeekPoints(SeekPoint(timeUs, of(timeUs / 1000)))
    }
}
