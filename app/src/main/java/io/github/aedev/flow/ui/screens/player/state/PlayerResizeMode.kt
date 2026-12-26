package io.github.aedev.flow.ui.screens.player.state

import androidx.annotation.StringRes
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.FullscreenPictureSize

/** Media3 `AspectRatioFrameLayout` resize modes, in the order the fullscreen button cycles them. */
internal object PlayerResizeMode {
    const val FIT = 0
    const val FILL = 1
    const val ZOOM = 2
    private const val COUNT = 3

    fun next(mode: Int): Int = (mode + 1) % COUNT
}

/**
 * The resize mode the surface draws with. Only fullscreen takes the button's choice ([override]);
 * the page player fits unless a panel holds it shorter than the video ([croppedByPanel]), and the
 * 360 view always fits. With no choice made, [startMode] applies to a video that faces the same way
 * as the fullscreen layout, where filling costs only the bars' worth.
 */
internal fun effectiveResizeMode(
    isFullscreen: Boolean,
    spherical: Boolean,
    override: Int?,
    startMode: Int,
    videoAspectRatio: Float,
    portraitLayout: Boolean,
    croppedByPanel: Boolean = false,
): Int =
    when {
        spherical -> PlayerResizeMode.FIT
        !isFullscreen -> if (croppedByPanel) PlayerResizeMode.ZOOM else PlayerResizeMode.FIT
        override != null -> override
        videoFacesLayout(videoAspectRatio, portraitLayout) -> startMode
        else -> PlayerResizeMode.FIT
    }

internal fun videoFacesLayout(
    videoAspectRatio: Float,
    portraitLayout: Boolean,
): Boolean = if (portraitLayout) videoAspectRatio < 1f else videoAspectRatio > 1f

internal fun FullscreenPictureSize.toResizeMode(): Int =
    when (this) {
        FullscreenPictureSize.FILL -> PlayerResizeMode.FILL
        FullscreenPictureSize.ZOOM -> PlayerResizeMode.ZOOM
        FullscreenPictureSize.FIT, FullscreenPictureSize.LAST_USED -> PlayerResizeMode.FIT
    }

internal fun pictureSizeOf(mode: Int): FullscreenPictureSize =
    when (mode) {
        PlayerResizeMode.FILL -> FullscreenPictureSize.FILL
        PlayerResizeMode.ZOOM -> FullscreenPictureSize.ZOOM
        else -> FullscreenPictureSize.FIT
    }

@StringRes
internal fun resizeModeLabel(mode: Int): Int =
    when (mode) {
        PlayerResizeMode.FILL -> R.string.resize_fill
        PlayerResizeMode.ZOOM -> R.string.resize_zoom
        else -> R.string.resize_fit
    }

/** How far, as a share of where the fingers started, a pinch-in has to close to leave a cropped picture. */
internal const val PINCH_TO_FIT_SPAN = 0.85f

/**
 * The resize mode a fullscreen pinch switches to, or null when it is an ordinary zoom. A fitted
 * picture released [inFillDetent] zooms to fill; a zoomed or stretched one at rest ([scale] 1x)
 * pinched in past [PINCH_TO_FIT_SPAN] goes back to fit. A pinch-in from further zoomed in only
 * zooms out.
 */
internal fun pinchResizeTarget(
    currentMode: Int,
    scale: Float,
    spanRatio: Float,
    inFillDetent: Boolean,
): Int? =
    when {
        currentMode == PlayerResizeMode.FIT -> PlayerResizeMode.ZOOM.takeIf { inFillDetent }
        scale <= 1f && spanRatio < PINCH_TO_FIT_SPAN -> PlayerResizeMode.FIT
        else -> null
    }
