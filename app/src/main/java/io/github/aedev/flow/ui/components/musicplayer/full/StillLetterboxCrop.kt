package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import io.github.aedev.flow.utils.ThumbnailUrlResolver

/**
 * Crops a video thumbnail's baked-in black bars off its top and bottom, each edge found on its own by
 * [LetterboxTrim.pictureRows]. Without it the still cover ends in a black strip, which its Reflection
 * mirror then opens with.
 */
internal object StillLetterboxCrop : Transformation() {
    private const val SAMPLE_ROWS = 180

    override val cacheKey: String = "stillLetterboxCrop"

    override suspend fun transform(
        input: Bitmap,
        size: Size,
    ): Bitmap {
        val sample = Bitmap.createScaledBitmap(input, LetterboxTrim.SAMPLE_WIDTH, SAMPLE_ROWS, true)
        val rows = LetterboxTrim.rowLevels(sample)
        if (sample !== input) sample.recycle()
        val picture = LetterboxTrim.pictureRows(rows, input.height)
        if (picture.first == 0 && picture.last == input.height - 1) return input
        return Bitmap.createBitmap(input, 0, picture.first, input.width, picture.last - picture.first + 1)
    }
}

/** Loads a YouTube video thumbnail [url] without its bars; album covers and other art load as they are. */
internal fun ImageRequest.Builder.withoutStillBars(url: String): ImageRequest.Builder =
    apply { if (ThumbnailUrlResolver.isYoutubeVideoThumbnail(url)) transformations(StillLetterboxCrop) }
