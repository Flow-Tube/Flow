package io.github.aedev.flow.ui.components.videoplayer.subtitle

import androidx.media3.common.text.Cue
import kotlin.math.floor
import kotlin.math.max

/**
 * Where captions sit, as a slider sets it. The player keeps a fixed range; fullscreen reaches as
 * high as this device's screen and ends on a "Top" stop that anchors captions to the picture's top.
 */
internal object SubtitlePosition {
    /** The stored position that means "at the top", kept apart from every gap a slider can set. */
    const val TOP = -1f
    const val STEP = 10f
    const val PLAYER_MAX = 300f

    fun isTop(position: Float): Boolean = position < 0f

    /** The highest gap the fullscreen slider offers on a screen [screenHeightDp] tall. */
    fun fullscreenMax(screenHeightDp: Float): Float = max(PLAYER_MAX, floor(screenHeightDp / STEP) * STEP)

    /** The slider's range, one step longer than [maxGap] so its last stop is "Top". */
    fun sliderRange(maxGap: Float): ClosedFloatingPointRange<Float> = 0f..(maxGap + STEP)

    /** The stops between the slider's ends, one every [STEP]. */
    fun sliderSteps(maxGap: Float): Int = (maxGap / STEP).toInt()

    fun toSlider(
        position: Float,
        maxGap: Float,
    ): Float = if (isTop(position)) maxGap + STEP else position.coerceIn(0f, maxGap)

    fun fromSlider(
        value: Float,
        maxGap: Float,
    ): Float = if (value > maxGap) TOP else value
}

/**
 * [cues] placed from the top of the picture down, in order, each starting on the line after the
 * one before it. Image cues keep the place their file gave them.
 */
internal fun topAnchored(cues: List<Cue>): List<Cue> {
    var line = 0
    return cues.map { cue ->
        val text = cue.text ?: return@map cue
        cue
            .buildUpon()
            .setLine(line.toFloat(), Cue.LINE_TYPE_NUMBER)
            .setLineAnchor(Cue.ANCHOR_TYPE_START)
            .build()
            .also { line += text.lines().size }
    }
}
