package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.ui.theme.ensureContrastOn
import io.github.aedev.flow.ui.utils.fadingEdge
import io.github.aedev.flow.ui.utils.rememberAnimationsEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val LYRICS_ANCHOR_RATIO = 0.35f
private val LYRICS_ITEM_FALLBACK_HEIGHT_DP = 68.dp
private val LYRICS_ITEM_GAP_DP = 16.dp
private val LYRICS_FADE_TOP_DP = 130.dp
private val LYRICS_FADE_BOTTOM_DP = 160.dp
private val LYRICS_RENDER_PADDING_DP = 420.dp
private const val LYRICS_ROWS_KEPT_NEAR_ACTIVE = 14
private const val LYRICS_PREVIEW_TIME = 8000L

/** The main lyric size, in sp, before long lines are scaled down. */
internal const val DEFAULT_LYRICS_TEXT_SIZE = 36f

/** For the full-screen lyrics on a tablet, where the default reads small from arm's length. */
internal const val LARGE_LYRICS_TEXT_SIZE = 44f

/** For the wide player's side pane, which is narrower than a phone. */
internal const val PANE_LYRICS_TEXT_SIZE = 30f

@Composable
internal fun InlineLyricsPanel(
    lyrics: String?,
    syncedLyrics: List<LyricsEntry>,
    positionProvider: () -> Long,
    isLoading: Boolean,
    accentColor: Color,
    onSeekTo: (Long) -> Unit,
    providerName: String = "",
    textAlign: TextAlign = TextAlign.Center,
    // User-tuned lyric timing nudge. Applied INSIDE the sync loops (which track the raw
    // player position for smoothness), so adjustments take effect live mid-line.
    syncOffsetMs: Long = 0L,
    // False while the host keeps the panel composed but hidden: the 80 ms sync loop and the
    // per-frame karaoke interpolation stop, everything else stays warm for an instant reopen.
    active: Boolean = true,
    // Paused, the sync loop waits for a seek or an offset change instead of ticking every 80 ms.
    isPlaying: Boolean = true,
    // What the lyrics are drawn over: accents are lifted to read against it, and a duet's second
    // singer takes its hue. Null keeps the accent as given.
    backdropColor: Color? = null,
    baseTextSize: Float = DEFAULT_LYRICS_TEXT_SIZE,
    display: LyricsDisplayOptions = LyricsDisplayOptions(),
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val expressiveAccent =
        remember(accentColor, backdropColor) {
            backdropColor?.let { ensureContrastOn(accentColor, it, minRatio = 4.5f) } ?: accentColor
        }
    val motionEnabled = rememberAnimationsEnabled()

    val lines =
        remember(lyrics, syncedLyrics) {
            buildLines(lyrics = lyrics, syncedLyrics = syncedLyrics)
        }
    val mergedLyricsList = remember(lines) { buildMergedLyricsList(lines) }
    val hasWordTimings = remember(lines) { lines.any { !it.words.isNullOrEmpty() } }
    val isSynced =
        remember(lines, syncedLyrics) {
            syncedLyrics.isNotEmpty() && entriesLookSynced(syncedLyrics) &&
                lines.any { it.time in 1L..999_999L }
        }

    val state = remember { LyricsPanelState(positionProvider()) }
    val panelPosition = remember(state) { { state.currentPosition } }
    val romanized by produceState<Pair<List<LyricsEntry>, List<String?>>?>(null, lines, display.showRomanization, display.autoRomanize) {
        value = lines to withContext(Dispatchers.Default) { lyricsRomanizations(lines, display) }
    }
    val romanizations = romanized?.takeIf { it.first === lines }?.second.orEmpty()
    val presentation =
        remember(
            lines,
            accentColor,
            backdropColor,
            baseTextSize,
            textAlign,
            display.showTranslation,
            romanizations,
            display.romanizationOnly,
        ) {
            lyricsPresentation(
                lines = lines,
                accent = accentColor,
                backdrop = backdropColor,
                baseTextSize = baseTextSize,
                userAlign = textAlign,
                showTranslation = display.showTranslation,
                romanizations = romanizations,
                romanizationOnly = display.romanizationOnly,
            )
        }
    LaunchedEffect(lines) { state.reset() }

    val latestSyncOffsetMs by rememberUpdatedState(syncOffsetMs)
    val smoothLines = display.animationStyle.smoothLines()
    LyricsPositionClock(
        lines = lines,
        hasWordTimings = hasWordTimings,
        active = active,
        isPlaying = isPlaying,
        syncOffsetMs = syncOffsetMs,
        state = state,
        positionProvider = positionProvider,
        smoothLines = smoothLines,
    )

    LaunchedEffect(state.scrollTargetIndex, state.isAutoScrollEnabled) {
        if (state.scrollTargetIndex != -1 && state.isAutoScrollEnabled) {
            state.follow(state.scrollTargetIndex)
        }
    }

    LaunchedEffect(state.isAutoScrollEnabled, state.lastPreviewTime) {
        if (!state.isAutoScrollEnabled && state.lastPreviewTime != 0L) {
            delay(LYRICS_PREVIEW_TIME)
            state.lastPreviewTime = 0L
            state.isAutoScrollEnabled = true
        }
    }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier =
            modifier
                .fillMaxSize()
                .then(if (display.keepScreenOn && active && isPlaying) Modifier.keepScreenOn() else Modifier),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = expressiveAccent,
                modifier = Modifier.align(Alignment.Center),
            )
            return@BoxWithConstraints
        }

        if (lines.isEmpty()) {
            Text(
                text =
                    androidx.compose.ui.res
                        .stringResource(R.string.lyrics_not_available),
                color = Color.White.copy(alpha = 0.58f),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center),
            )
            return@BoxWithConstraints
        }

        val maxHeightPx = constraints.maxHeight.toFloat()
        val anchorY = maxHeightPx * LYRICS_ANCHOR_RATIO
        val itemHeights = remember(lines, mergedLyricsList) { mutableStateMapOf<Int, Int>() }
        var isInitialLayout by remember(lines, mergedLyricsList) { mutableStateOf(true) }
        var flingJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val velocityTracker = remember { VelocityTracker() }
        val decayAnimSpec = remember { exponentialDecay<Float>(frictionMultiplier = 1.8f) }
        val activeListIndex by remember(mergedLyricsList, state.deferredCurrentLineIndex) {
            derivedStateOf { listIndexOfLine(mergedLyricsList, state.deferredCurrentLineIndex) }
        }

        val metrics =
            remember(density) {
                with(density) {
                    LyricsRowMetrics(
                        lineHeightPx = LYRICS_ITEM_FALLBACK_HEIGHT_DP.toPx(),
                        indicatorHeightPx = 72.dp.toPx(),
                        gapPx = LYRICS_ITEM_GAP_DP.toPx(),
                    )
                }
            }
        val positions =
            remember(itemHeights.toMap(), activeListIndex, mergedLyricsList) {
                lyricsRowOffsets(mergedLyricsList, itemHeights, activeListIndex, metrics)
            }
        val minOffset = remember(positions, mergedLyricsList) { lyricsMinScrollOffset(positions, mergedLyricsList.size) }
        val maxOffset = remember(positions) { lyricsMaxScrollOffset(positions) }

        val scrollClampMin = minOf(minOffset, maxOffset)
        val scrollClampMax = maxOf(minOffset, maxOffset)
        // Read inside the gesture, not as its keys: a row measured mid-drag moves the limits, and a
        // restarted pointerInput drops the finger until it lifts (#2448).
        val dragLimits by rememberUpdatedState(scrollClampMin..scrollClampMax)
        val layingOut by rememberUpdatedState(isInitialLayout)
        val renderPaddingPx = with(density) { LYRICS_RENDER_PADDING_DP.toPx() }
        // Derived, so a drag recomposes the list only when a row comes into or leaves range.
        val visibleRows by remember(positions, activeListIndex, mergedLyricsList, anchorY, maxHeightPx, renderPaddingPx) {
            derivedStateOf {
                lyricsVisibleRows(
                    itemCount = mergedLyricsList.size,
                    activeIndex = activeListIndex,
                    offsets = positions,
                    fallbackLineHeightPx = metrics.lineHeightPx,
                    scrollOffset = state.userManualOffset,
                    anchorY = anchorY,
                    viewportHeightPx = maxHeightPx,
                    paddingPx = renderPaddingPx,
                )
            }
        }

        // Worked out once per line change, from where the rows are as it happens.
        val cascade =
            remember(activeListIndex, smoothLines, mergedLyricsList) {
                if (!smoothLines) {
                    null
                } else {
                    val onScreen =
                        lyricsVisibleRows(
                            itemCount = mergedLyricsList.size,
                            activeIndex = activeListIndex,
                            offsets = positions,
                            fallbackLineHeightPx = metrics.lineHeightPx,
                            scrollOffset = 0f,
                            anchorY = anchorY,
                            viewportHeightPx = maxHeightPx,
                            paddingPx = 0f,
                        )
                    lyricsCascade(
                        previousIndex = listIndexOfLine(mergedLyricsList, state.previousLineIndex),
                        targetIndex = activeListIndex,
                        seek = state.lastMoveWasSeek,
                        firstVisible = if (onScreen.isEmpty()) activeListIndex else onScreen.first,
                        lastVisible = if (onScreen.isEmpty()) activeListIndex else onScreen.last,
                    )
                }
            }

        val resyncToCurrentLine = {
            flingJob?.cancel()
            val target = mainLineAt(lines, state.currentPosition) ?: state.scrollTargetIndex
            if (target != -1) {
                val listIndex =
                    mergedLyricsList
                        .indexOfFirst {
                            it is LyricsListItem.Line && it.index == target
                        }.coerceAtLeast(0)
                state.userManualOffset += positions[listIndex] ?: 0f
            }
            state.resync(lines)
        }

        LaunchedEffect(scrollClampMin, scrollClampMax) {
            state.userManualOffset = state.userManualOffset.coerceIn(scrollClampMin, scrollClampMax)
        }

        LaunchedEffect(state.isAutoScrollEnabled, lines) {
            if (state.isAutoScrollEnabled) {
                val start = state.userManualOffset
                if (abs(start) < 1f) {
                    state.userManualOffset = 0f
                    return@LaunchedEffect
                }
                val anim = Animatable(start)
                var lastValue = start
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween((abs(start) / 4f).toInt().coerceIn(200, 600), easing = FastOutSlowInEasing),
                ) {
                    state.userManualOffset += value - lastValue
                    lastValue = value
                }
                state.userManualOffset = 0f
            }
        }

        LaunchedEffect(lines, mergedLyricsList.size, activeListIndex) {
            if (mergedLyricsList.isNotEmpty()) {
                isInitialLayout = true
                snapshotFlow {
                    val h = itemHeights.toMap()
                    val windowStart = (activeListIndex - 8).coerceAtLeast(0)
                    val windowEnd = (activeListIndex + 12).coerceAtMost(mergedLyricsList.size - 1)
                    (windowStart..windowEnd).all { h.containsKey(it) }
                }.first { it }
                isInitialLayout = false
            }
        }

        if (isSynced && active && isPlaying && state.isAutoScrollEnabled) {
            CurrentLineAnnouncer { lines.getOrNull(state.deferredCurrentLineIndex)?.text.orEmpty() }
        }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .fadingEdge(top = LYRICS_FADE_TOP_DP, bottom = LYRICS_FADE_BOTTOM_DP)
                    .clipToBounds()
                    .pointerInput(Unit) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (layingOut) continue
                                flingJob?.cancel()
                                velocityTracker.resetTracking()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)

                                var totalDrag = 0f
                                var isDragging = false

                                verticalDrag(down.id) { change ->
                                    val delta = change.positionChange().y
                                    totalDrag += abs(delta)

                                    if (!isDragging && totalDrag > touchSlop) {
                                        isDragging = true
                                    }

                                    if (isDragging) {
                                        val next = (state.userManualOffset + delta).coerceIn(dragLimits)
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        if (next != state.userManualOffset) {
                                            state.onUserScroll(next, System.currentTimeMillis())
                                        }
                                        // Consumed at the first and last line too, or the player card's own drag
                                        // takes the move and slides the whole player under the lyrics (#2668).
                                        change.consume()
                                    }
                                }

                                if (isDragging) {
                                    val velocity = velocityTracker.calculateVelocity().y
                                    flingJob =
                                        scope.launch {
                                            AnimationState(initialValue = state.userManualOffset, initialVelocity = velocity)
                                                .animateDecay(decayAnimSpec) {
                                                    val clamped = value.coerceIn(dragLimits)
                                                    state.userManualOffset = clamped
                                                    if (value != clamped) cancelAnimation()
                                                }
                                        }
                                }
                            }
                        }
                    },
        ) {
            mergedLyricsList.forEachIndexed { listIndex, listItem ->
                if (listIndex !in visibleRows && abs(listIndex - activeListIndex) > LYRICS_ROWS_KEPT_NEAR_ACTIVE) return@forEachIndexed

                key(listItem) {
                    LyricsListRow(
                        listItem = listItem,
                        distance = abs(listIndex - activeListIndex),
                        moveDelayMs = lyricsRowDelayMs(listIndex, activeListIndex, cascade),
                        targetOffset = anchorY + positions.getOrDefault(listIndex, (listIndex - activeListIndex) * metrics.lineHeightPx),
                        isInitialLayout = isInitialLayout,
                        state = state,
                        lines = lines,
                        presentation = presentation,
                        isSynced = isSynced,
                        active = active,
                        isPlaying = isPlaying,
                        syncOffsetMs = latestSyncOffsetMs,
                        motionEnabled = motionEnabled,
                        blurOtherLines = display.blurOtherLines,
                        animationStyle = display.animationStyle,
                        glow = display.glow,
                        indicatorColor = expressiveAccent,
                        positionProvider = panelPosition,
                        onHeight = { itemHeights[listIndex] = it },
                        onLineClick = { index, item ->
                            if (isSynced) {
                                val seekTarget = item.time.coerceAtLeast(0L)
                                val duration = EnhancedMusicPlayerManager.getDuration()
                                if (duration <= 0L || seekTarget < duration + 30_000L) {
                                    onSeekTo(seekTarget)
                                }
                                state.jumpTo(index)
                            }
                        },
                    )
                }
            }
        }

        LyricsResyncButton(
            visible = !state.isAutoScrollEnabled && isSynced,
            accent = expressiveAccent,
            onClick = resyncToCurrentLine,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
        )
        LyricsProviderLabel(
            providerName = providerName,
            accent = expressiveAccent,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 38.dp),
        )
    }
}

/**
 * Reads each new line to TalkBack as it becomes current. A polite live region waits for the user
 * to finish what they are doing, and the reader only recomposes this node on a line change.
 */
@Composable
private fun CurrentLineAnnouncer(currentLine: () -> String) {
    val text by remember { derivedStateOf(currentLine) }
    Box(
        modifier =
            Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = text
                },
    )
}

/** The list row of line [lineIndex]: the line itself, or the break that follows it. */
private fun listIndexOfLine(
    items: List<LyricsListItem>,
    lineIndex: Int,
): Int =
    items
        .indexOfFirst {
            (it is LyricsListItem.Line && it.index == lineIndex) ||
                (it is LyricsListItem.Indicator && it.afterLineIndex == lineIndex)
        }.coerceAtLeast(0)
