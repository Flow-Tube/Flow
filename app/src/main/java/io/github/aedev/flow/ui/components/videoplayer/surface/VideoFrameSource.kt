package io.github.aedev.flow.ui.components.videoplayer.surface

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import kotlin.math.roundToInt

/** A frame read back from the video, or why there is none. */
sealed interface FrameCapture {
    class Frame(
        val bitmap: Bitmap,
    ) : FrameCapture

    /** Nothing is drawn yet, or the surface is being re-created. */
    data object NotReady : FrameCapture

    /** The surface can never be read, such as a protected one. */
    data object Failed : FrameCapture
}

/** The view the player draws the video into, so the frame on screen can be read back from it. */
class VideoFrameSource {
    internal var view: View? = null

    /** The frame on screen at [width] × [height]. Call it on the main thread. */
    suspend fun capture(
        width: Int,
        height: Int,
    ): FrameCapture {
        val surface = view?.takeIf { it.width > 0 && it.height > 0 } ?: return FrameCapture.NotReady
        if (width <= 0 || height <= 0) return FrameCapture.NotReady
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return when (captureSurface(surface, bitmap, Handler(Looper.getMainLooper()))) {
            CAPTURE_OK -> {
                FrameCapture.Frame(bitmap)
            }

            CAPTURE_UNSUPPORTED -> {
                bitmap.recycle()
                FrameCapture.Failed
            }

            else -> {
                bitmap.recycle()
                FrameCapture.NotReady
            }
        }
    }
}

/** The long side a saved frame is held to, so an 8K frame does not need a 130 MB bitmap. */
private const val MAX_FRAME_SIDE = 4096

/**
 * The size of a saved frame: the video's own pixels, widened by a non-square [pixelRatio] as the
 * player shows them, and scaled down only past [MAX_FRAME_SIDE].
 */
internal fun savedFrameSize(
    videoWidth: Int,
    videoHeight: Int,
    pixelRatio: Float,
): Pair<Int, Int>? {
    if (videoWidth <= 0 || videoHeight <= 0) return null
    val width = videoWidth * (pixelRatio.takeIf { it > 0f } ?: 1f)
    val height = videoHeight.toFloat()
    val scale = minOf(1f, MAX_FRAME_SIDE / maxOf(width, height))
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}

private val UNSAFE_FILE_NAME_CHARS = Regex("""[\\/:*?"<>|\p{Cc}]""")
private const val MAX_FILE_NAME_LENGTH = 80
private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60

/** "Title 1h02m03s.png", the name Flow Desktop gives a saved frame. */
internal fun frameFileName(
    title: String?,
    positionMs: Long,
): String {
    val total = (positionMs / 1000).coerceAtLeast(0)
    val hours = total / SECONDS_PER_HOUR
    val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val seconds = total % SECONDS_PER_MINUTE
    val pad = { value: Long -> value.toString().padStart(2, '0') }
    val stamp =
        when {
            hours > 0 -> "${hours}h${pad(minutes)}m${pad(seconds)}s"
            minutes > 0 -> "${minutes}m${pad(seconds)}s"
            else -> "${seconds}s"
        }
    val named = "${title?.trim()?.ifEmpty { null } ?: "Flow"} $stamp"
    val safe =
        named
            .replace(UNSAFE_FILE_NAME_CHARS, "_")
            .trim()
            .take(MAX_FILE_NAME_LENGTH)
            .trim()
            .ifEmpty { "flow-frame" }
    return "$safe.png"
}
