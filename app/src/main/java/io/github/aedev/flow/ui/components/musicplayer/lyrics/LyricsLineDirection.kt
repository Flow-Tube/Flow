package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.text.style.TextAlign
import java.text.Bidi

/**
 * The side a lyric line sits on. Start and end follow the line's own script, so a Pashto or Arabic
 * line set to start sits on the right even in a left-to-right app (#2750), and a Latin line in the
 * same song stays on the left. Other alignments pass through.
 */
internal fun lyricLineAlign(
    align: TextAlign,
    text: String,
): TextAlign {
    if (align != TextAlign.Start && align != TextAlign.End) return align
    val rightToLeft = !Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight()
    val atStart = align == TextAlign.Start
    return if (atStart != rightToLeft) TextAlign.Left else TextAlign.Right
}
