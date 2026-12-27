package io.github.aedev.flow.ui.components.shared.card

import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.DeArrowLookup

/** What a card's thumbnail loads: [url] null holds the empty container, [youTubeFrames] as in [VideoCardState]. */
internal data class CardThumbnail(
    val url: String?,
    val youTubeFrames: Boolean,
)

/** Which image DeArrow leaves on a card. */
internal enum class DeArrowThumbnailMode {
    /** DeArrow's thumbnail when it has one, else the uploader's. */
    Default,

    /** Never the uploader's thumbnail: DeArrow's, or else a frame YouTube takes from the video (#1633). */
    FramesOnly,

    /** Titles only: the uploader's thumbnail stays and no DeArrow image is requested (#2841). */
    UploaderOnly,
    ;

    fun useRandomFrame(randomFrameSetting: Boolean): Boolean =
        when (this) {
            Default -> randomFrameSetting
            FramesOnly -> true
            UploaderOnly -> false
        }
}

/** Titles only wins over thumbnails only, so turning it on never leaves a card without the uploader's image. */
internal val VideoCardPreferences.deArrowThumbnailMode: DeArrowThumbnailMode
    get() =
        when {
            !deArrowEnabled -> DeArrowThumbnailMode.Default
            deArrowTitlesOnly -> DeArrowThumbnailMode.UploaderOnly
            deArrowThumbnailsOnly -> DeArrowThumbnailMode.FramesOnly
            else -> DeArrowThumbnailMode.Default
        }

/**
 * The card's image under DeArrow. In [DeArrowThumbnailMode.FramesOnly] the uploader's thumbnail is
 * never requested: the card waits for DeArrow's answer, then shows DeArrow's frame or YouTube's own.
 * Shorts, live and upcoming videos and device files keep their own image, since YouTube has no frame
 * for them. In [DeArrowThumbnailMode.UploaderOnly] the card keeps the uploader's image and never waits.
 */
internal object CardThumbnailPolicy {
    fun resolve(
        video: Video,
        lookup: DeArrowLookup,
        mode: DeArrowThumbnailMode,
    ): CardThumbnail {
        if (mode == DeArrowThumbnailMode.UploaderOnly) return CardThumbnail(url = video.thumbnailUrl, youTubeFrames = false)
        val framesOnly = mode == DeArrowThumbnailMode.FramesOnly && keepsNoOwnImage(video)
        if (framesOnly && !lookup.answered) return CardThumbnail(url = null, youTubeFrames = true)
        return CardThumbnail(
            url = lookup.result?.thumbnailUrl ?: video.thumbnailUrl,
            youTubeFrames = framesOnly || lookup.result?.youTubeFrames == true,
        )
    }

    private fun keepsNoOwnImage(video: Video): Boolean =
        !video.isShort && !video.isLive && !video.isUpcoming && !LocalMediaIds.isLocal(video.id)
}
