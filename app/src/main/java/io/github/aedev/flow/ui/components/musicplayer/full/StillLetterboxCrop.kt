package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlin.math.ceil

/**
 * Crops a video thumbnail's baked-in black bars, its top and bottom edges found on their own by
 * [LetterboxTrim.pictureRows] and its side bars by [LetterboxTrim.sideFraction]. Without it the still cover ends in
 * a black strip, which its Reflection mirror then opens with.
 */
internal object StillLetterboxCrop : Transformation() {
    override val cacheKey: String = "stillLetterboxCrop2"

    override suspend fun transform(
        input: Bitmap,
        size: Size,
    ): Bitmap {
        val rowLevels = input.levels(LetterboxTrim.SAMPLE_ACROSS, LetterboxTrim.SAMPLE_LENGTH, LetterboxTrim::rowLevels)
        val columnLevels = input.levels(LetterboxTrim.SAMPLE_LENGTH, LetterboxTrim.SAMPLE_ACROSS, LetterboxTrim::columnLevels)
        val rows = LetterboxTrim.pictureRows(rowLevels, input.height)
        val side = ceil(input.width * (LetterboxTrim.sideFraction(columnLevels) ?: 0f)).toInt()
        if (rows.first == 0 && rows.last == input.height - 1 && side == 0) return input
        return Bitmap.createBitmap(input, side, rows.first, input.width - 2 * side, rows.last - rows.first + 1)
    }

    private fun Bitmap.levels(
        width: Int,
        height: Int,
        read: (Bitmap) -> IntArray,
    ): IntArray {
        val sample = Bitmap.createScaledBitmap(this, width, height, true)
        return read(sample).also { if (sample !== this) sample.recycle() }
    }
}

/** Loads a YouTube video thumbnail [url] without its bars; album covers and other art load as they are. */
internal fun ImageRequest.Builder.withoutStillBars(url: String): ImageRequest.Builder =
    apply { if (ThumbnailUrlResolver.isYoutubeVideoThumbnail(url)) transformations(StillLetterboxCrop) }
