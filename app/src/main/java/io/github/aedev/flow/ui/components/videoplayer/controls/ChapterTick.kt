package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.github.aedev.flow.innertube.models.response.VideoChapter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/**
 * A tick each time a scrub carries the playhead into another chapter (#2146), the same edge the read-out's
 * chapter label changes at. Composed only while scrubbing, and the position is read in the flow rather than
 * in composition, so nothing runs between scrubs.
 *
 * SegmentTick rather than SegmentFrequentTick: below Android 14 androidx.core plays the latter as CLOCK_TICK,
 * which most phones render as a barely felt texture.
 */
@Composable
internal fun ChapterTickEffect(
    isScrubbing: Boolean,
    positionProvider: () -> Long,
    chapters: List<VideoChapter>,
) {
    if (!isScrubbing || chapters.size < 2) return
    val haptics = LocalHapticFeedback.current
    val position by rememberUpdatedState(positionProvider)
    LaunchedEffect(chapters) {
        snapshotFlow { chapterIndexAt(position(), chapters) }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
}
