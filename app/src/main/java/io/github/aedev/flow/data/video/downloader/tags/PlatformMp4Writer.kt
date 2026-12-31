package io.github.aedev.flow.data.video.downloader.tags

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.Closeable
import java.nio.ByteBuffer

/**
 * Android's own MP4 writer, for files whose index does not fit in the app's heap (#3134): it keeps
 * the index in native memory. It takes no VP9, writes no metadata and puts the index last, so
 * [Mp4Remuxer] uses Media3's writer whenever that fits.
 */
internal class PlatformMp4Writer(
    path: String,
    formats: List<MediaFormat>,
) : Closeable {
    private val muxer = MediaMuxer(path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private val tracks: List<Int>

    init {
        try {
            tracks = formats.map(muxer::addTrack)
            muxer.start()
        } catch (e: Exception) {
            muxer.release()
            throw e
        }
    }

    fun write(
        track: Int,
        sample: ByteBuffer,
        timeUs: Long,
        isKeyFrame: Boolean,
    ) {
        info.set(sample.position(), sample.remaining(), timeUs, if (isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        muxer.writeSampleData(tracks[track], sample, info)
    }

    /** Writes the index. A file closed without it is not playable. */
    fun finish() = muxer.stop()

    override fun close() = muxer.release()

    companion object {
        /** Whether an MP4 from [MediaMuxer] can hold video of [codecKey]: av1 only since Android 14, vp9 never. */
        fun canWrite(
            codecKey: String,
            sdk: Int = Build.VERSION.SDK_INT,
        ): Boolean =
            when (codecKey) {
                "h264", "hevc" -> true
                "av1" -> sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                else -> false
            }
    }
}
