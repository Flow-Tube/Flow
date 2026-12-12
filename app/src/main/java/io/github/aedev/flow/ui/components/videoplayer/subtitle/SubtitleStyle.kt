package io.github.aedev.flow.ui.components.videoplayer.subtitle

import androidx.compose.ui.graphics.Color

/** The outline Media3 can draw around caption text. */
enum class SubtitleEdgeType {
    NONE,
    OUTLINE,
    DROP_SHADOW,
    RAISED,
    DEPRESSED,
}

/** [LINES] is Media3's strip behind each line; [BOX] is one rounded box around the whole caption. */
enum class SubtitleBoxShape { LINES, BOX }

/** [APP] follows the app font, [IMPORTED] uses the font file imported in Appearance › Font. */
enum class SubtitleFont { APP, SYSTEM, IMPORTED }

/**
 * How captions look. [backgroundColor] sits behind the text itself and [windowColor] behind the
 * whole caption. In [SubtitleBoxShape.BOX] the background fills the one box, and [cornerRadius] and
 * [borderWidth] are in dp. [bottomPadding], [fullscreenBottomPadding] and [verticalFullscreenBottomPadding]
 * are the gap in dp between the bottom of the picture and the lowest line, in the player, in
 * landscape fullscreen and in vertical fullscreen.
 */
data class SubtitleStyle(
    val fontSize: Float = 14f,
    val textColor: Color = Color.White,
    val backgroundColor: Color = Color.Black.copy(alpha = 0.6f),
    val windowColor: Color = Color.Transparent,
    val edgeType: SubtitleEdgeType = SubtitleEdgeType.NONE,
    val edgeColor: Color = Color.Black,
    val isBold: Boolean = true,
    val bottomPadding: Float = DEFAULT_BOTTOM_PADDING,
    val fullscreenBottomPadding: Float = DEFAULT_BOTTOM_PADDING,
    val verticalFullscreenBottomPadding: Float = DEFAULT_BOTTOM_PADDING,
    val boxShape: SubtitleBoxShape = SubtitleBoxShape.LINES,
    val cornerRadius: Float = 0f,
    val borderWidth: Float = 0f,
    val borderColor: Color = Color.White,
    val font: SubtitleFont = SubtitleFont.APP,
) {
    fun bottomPaddingFor(
        isFullscreen: Boolean,
        isVertical: Boolean,
    ): Float =
        when {
            !isFullscreen -> bottomPadding
            isVertical -> verticalFullscreenBottomPadding
            else -> fullscreenBottomPadding
        }

    companion object {
        const val DEFAULT_BOTTOM_PADDING = 48f
    }
}
