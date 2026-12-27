package io.github.aedev.flow.ui.components.videoplayer.gesture

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import io.github.aedev.flow.data.local.ControlsShowDelay
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.shared.NORMAL_PLAYBACK_SPEED
import io.github.aedev.flow.ui.components.shared.SpeedSwipeStepTravel
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LongPressBottomExclusion = 40.dp
private val LongPressBottomExclusionFullscreen = 28.dp
private val HoldSlideDeadZone = 24.dp

internal fun Modifier.playerTapGestures(
    isSpeedBoostActive: State<Boolean>,
    onSpeedBoostChange: State<(Boolean) -> Unit>,
    showControls: State<Boolean>,
    onShowControlsChange: State<(Boolean) -> Unit>,
    onShowSeekBackChange: State<(Boolean) -> Unit>,
    onShowSeekForwardChange: State<(Boolean) -> Unit>,
    onSeekAccumulate: State<(Int) -> Unit>,
    currentPosition: State<() -> Long>,
    duration: State<Long>,
    onNormalSpeedChange: State<(Float) -> Unit>,
    isFullscreen: State<Boolean>,
    doubleTapSeekMs: State<Long>,
    seekZoneFraction: State<Float>,
    seekZoneReachesEdges: State<Boolean>,
    controlsShowDelay: State<ControlsShowDelay>,
    longPressPlaybackSpeed: State<Float>,
    holdSpeedSlide: State<Boolean>,
    speedStep: State<Float>,
    isRtl: State<Boolean>,
    onBoostSpeedChange: State<(Float) -> Unit>,
    isSeekForwardActive: State<Boolean>,
    isSeekBackActive: State<Boolean>,
    sideEdgeIgnorePx: State<Float>,
    onTapWindowChange: State<(Boolean) -> Unit>,
    haptics: HapticFeedback,
): Modifier {
    val currentIsSpeedBoostActive by isSpeedBoostActive
    val currentOnSpeedBoostChange by onSpeedBoostChange
    val currentShowControls by showControls
    val currentOnShowControlsChange by onShowControlsChange
    val currentOnShowSeekBackChange by onShowSeekBackChange
    val currentOnShowSeekForwardChange by onShowSeekForwardChange
    val currentOnSeekAccumulate by onSeekAccumulate
    val currentPositionProvider by currentPosition
    val currentDuration by duration
    val currentOnNormalSpeedChange by onNormalSpeedChange
    val currentIsFullscreen by isFullscreen
    val currentDoubleTapSeekMs by doubleTapSeekMs
    val currentSeekZoneFraction by seekZoneFraction
    val currentSeekZoneReachesEdges by seekZoneReachesEdges
    val currentControlsShowDelay by controlsShowDelay
    val currentLongPressPlaybackSpeed by longPressPlaybackSpeed
    val currentHoldSpeedSlide by holdSpeedSlide
    val currentSpeedStep by speedStep
    val currentIsRtl by isRtl
    val currentOnBoostSpeedChange by onBoostSpeedChange
    val currentIsSeekForwardActive by isSeekForwardActive
    val currentIsSeekBackActive by isSeekBackActive
    val currentSideEdgeIgnorePx by sideEdgeIgnorePx
    val currentOnTapWindowChange by onTapWindowChange

    return this.pointerInput(Unit) {
        var accumulatedForwardMs = 0L
        var accumulatedBackMs = 0L
        var lastForwardTapTime = 0L
        var lastBackTapTime = 0L
        var pendingForwardTargetMs: Long? = null
        var pendingBackTargetMs: Long? = null
        var speedBeforeLongPress: Float? = null
        var slide: HoldSpeedSlide? = null

        var revealedOnTap = false
        var revealAfterWindow = false
        var delayedReveal: Job? = null

        fun cancelDelayedReveal() {
            delayedReveal?.cancel()
            delayedReveal = null
        }

        fun zoneOf(x: Float): TapZone =
            tapZoneOf(
                x = x,
                width = size.width.toFloat(),
                sideFraction = if (currentDoubleTapSeekMs > 0L) currentSeekZoneFraction else 0f,
                edgePx = tapEdgePx(currentSeekZoneReachesEdges, currentSideEdgeIgnorePx),
            )

        fun applyZoneSeek(forward: Boolean) {
            val manager = EnhancedPlayerManager.getInstance()
            if (manager.playerState.value.isSeekLocked) return
            val player = manager.getPlayer()
            val isLive = manager.playerState.value.isLive || player?.isCurrentMediaItemLive == true
            val playerPosition = player?.currentPosition ?: currentPositionProvider()
            val step = currentDoubleTapSeekMs
            val now = SystemClock.uptimeMillis()

            val target =
                if (forward) {
                    currentOnShowSeekBackChange(false)
                    accumulatedBackMs = 0L
                    lastBackTapTime = 0L
                    pendingBackTargetMs = null

                    val continuing = now - lastForwardTapTime < DOUBLE_TAP_SEEK_WINDOW_MS
                    accumulatedForwardMs = if (continuing) accumulatedForwardMs + step else step
                    lastForwardTapTime = now
                    val base = pendingForwardTargetMs?.takeIf { continuing } ?: playerPosition
                    (base + step).coerceAtMost(currentDuration).also {
                        pendingForwardTargetMs = it
                        currentOnSeekAccumulate((accumulatedForwardMs / 1000L).toInt())
                        currentOnShowSeekForwardChange(true)
                    }
                } else {
                    currentOnShowSeekForwardChange(false)
                    accumulatedForwardMs = 0L
                    lastForwardTapTime = 0L
                    pendingForwardTargetMs = null

                    val continuing = now - lastBackTapTime < DOUBLE_TAP_SEEK_WINDOW_MS
                    accumulatedBackMs = if (continuing) accumulatedBackMs + step else step
                    lastBackTapTime = now
                    val base = pendingBackTargetMs?.takeIf { continuing } ?: playerPosition
                    (base - step).coerceAtLeast(0L).also {
                        pendingBackTargetMs = it
                        currentOnSeekAccumulate(-(accumulatedBackMs / 1000L).toInt())
                        currentOnShowSeekBackChange(true)
                    }
                }

            if (isLive) manager.seekToLiveTimeline(target) else manager.seekTo(target)
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }

        fun togglePlayPause() {
            val manager = EnhancedPlayerManager.getInstance()
            val player = manager.getPlayer() ?: return
            when {
                player.playbackState == Player.STATE_ENDED -> manager.replay()
                player.isPlaying -> manager.pause()
                else -> manager.play()
            }
        }

        coroutineScope {
            detectPlayerTaps(
                isEdge = { offset -> zoneOf(offset.x) == TapZone.EDGE },
                isNearEdge = { offset -> offset.x < currentSideEdgeIgnorePx || offset.x > size.width - currentSideEdgeIgnorePx },
                onTapWindowChange = { open -> currentOnTapWindowChange(open) },
                onTapUp = { offset ->
                    if (!currentIsSpeedBoostActive) {
                        val zone = zoneOf(offset.x)
                        val tap =
                            PlayerTapPolicy.onTapUp(
                                zone = zone,
                                controlsShown = currentShowControls,
                                seekBackActive = currentIsSeekBackActive,
                                seekForwardActive = currentIsSeekForwardActive,
                                showDelay = currentControlsShowDelay,
                            )
                        cancelDelayedReveal()
                        revealedOnTap = tap == PlayerTapUp.SHOW_CONTROLS
                        revealAfterWindow = tap == PlayerTapUp.SHOW_AFTER_WINDOW
                        when (tap) {
                            PlayerTapUp.CONTINUE_SEEK -> {
                                applyZoneSeek(forward = zone == TapZone.FORWARD)
                            }

                            PlayerTapUp.SHOW_CONTROLS -> {
                                currentOnShowControlsChange(true)
                            }

                            PlayerTapUp.SHOW_AFTER_DELAY -> {
                                val delayMs = currentControlsShowDelay.storedMs.toLong()
                                delayedReveal =
                                    launch {
                                        delay(delayMs)
                                        revealedOnTap = true
                                        currentOnShowControlsChange(true)
                                    }
                            }

                            PlayerTapUp.SHOW_AFTER_WINDOW -> {
                                Unit
                            }

                            PlayerTapUp.HIDE_CONTROLS -> {
                                currentOnShowControlsChange(false)
                            }
                        }
                    }
                },
                onSingleTapConfirmed = {
                    // A window shorter than the delay closes first: the tap is a single tap, so it shows now.
                    if (revealAfterWindow || delayedReveal?.isActive == true) currentOnShowControlsChange(true)
                    cancelDelayedReveal()
                    revealAfterWindow = false
                },
                onDoubleTap = { offset ->
                    cancelDelayedReveal()
                    revealAfterWindow = false
                    val zone = zoneOf(offset.x)
                    if (PlayerTapPolicy.hidesControlsOnDoubleTap(zone, revealedOnTap)) {
                        currentOnShowControlsChange(false)
                    }
                    revealedOnTap = false

                    when (zone) {
                        TapZone.BACK -> applyZoneSeek(forward = false)
                        TapZone.FORWARD -> applyZoneSeek(forward = true)
                        TapZone.CENTER -> togglePlayPause()
                        TapZone.EDGE -> Unit
                    }
                },
                onLongPress = { offset ->
                    if (currentLongPressPlaybackSpeed <= 0f) return@detectPlayerTaps false

                    val bottomExclusion = if (currentIsFullscreen) LongPressBottomExclusionFullscreen else LongPressBottomExclusion
                    if (offset.y > size.height - bottomExclusion.toPx()) return@detectPlayerTaps false

                    val manager = EnhancedPlayerManager.getInstance()
                    val player = manager.getPlayer()
                    if (player == null || currentIsSpeedBoostActive) {
                        false
                    } else {
                        val restoreSpeed = PlayerSpeedBoost.speedToRestore(manager, player)
                        val boostSpeed =
                            PlayerSpeedBoost.boostedPlaybackSpeed(
                                currentSpeed = restoreSpeed,
                                targetSpeed = currentLongPressPlaybackSpeed,
                            )
                        speedBeforeLongPress = restoreSpeed
                        slide =
                            if (currentHoldSpeedSlide) {
                                HoldSpeedSlide(
                                    startSpeed = boostSpeed,
                                    step = currentSpeedStep,
                                    isLive = manager.playerState.value.isLive || player.isCurrentMediaItemLive,
                                    isRtl = currentIsRtl,
                                    deadZonePx = HoldSlideDeadZone.toPx(),
                                    stepTravelPx = SpeedSwipeStepTravel.toPx(),
                                )
                            } else {
                                null
                            }
                        currentOnNormalSpeedChange(restoreSpeed)
                        currentOnBoostSpeedChange(boostSpeed)
                        currentOnSpeedBoostChange(true)
                        manager.beginSpeedBoost(boostSpeed)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        true
                    }
                },
                onHoldMove = { travel ->
                    val held = slide
                    val next = held?.moveTo(travel)
                    if (held != null && next != null) {
                        EnhancedPlayerManager.getInstance().setPlaybackSpeed(next)
                        currentOnBoostSpeedChange(next)
                        val landmark = next == NORMAL_PLAYBACK_SPEED || next == held.startSpeed
                        haptics.performHapticFeedback(
                            if (landmark) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentFrequentTick,
                        )
                    }
                },
                onLongPressReleased = {
                    slide = null
                    val restoreSpeed = speedBeforeLongPress
                    if (restoreSpeed != null) {
                        EnhancedPlayerManager.getInstance().endSpeedBoost(restoreSpeed)
                        currentOnNormalSpeedChange(restoreSpeed)
                        speedBeforeLongPress = null
                        currentOnSpeedBoostChange(false)
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    }
                },
            )
        }
    }
}

/**
 * Tap detection that reports the up event before the double-tap window has resolved.
 *
 * `detectTapGestures` withholds its tap callback until the double-tap timeout expires whenever an
 * `onDoubleTap` is supplied. The player needs the opposite ordering: [onTapUp] runs the instant the
 * finger lifts, so the controls show or hide and a running seek accumulation continues without the
 * wait, and [onDoubleTap] follows only when a second touch lands inside the window.
 *
 * A touch that starts on [isEdge] may belong to the system back gesture, whose down reaches the app
 * before the system cancels it: such a touch never opens the double-tap window and never counts as a
 * second tap. The double tap fires on the second up, which a cancel never is. [isNearEdge] is the
 * same strip whatever the zone setting: a slow back swipe can outlast the long-press timeout before
 * the system takes it, so a touch starting there never long-presses even where taps reach the edge.
 *
 * [onSingleTapConfirmed] follows when the window closes without a second tap, so a reveal held
 * back for the window (#2751) happens only for a tap that was not the first of a double tap.
 * [onTapWindowChange] reports the double-tap window, so the controls the first tap revealed can
 * leave the second tap to this detector (#1308). It is closed in a finally: the modifier is removed
 * mid-gesture on minimise, PiP and touch lock, and a window left open would lock the controls.
 * [onLongPress] reports whether it boosted the speed; only then is the press held, and
 * [onLongPressReleased] runs in a finally for the same reason, so a hold never leaves the speed boosted.
 * [onHoldMove] gets the held finger's travel from where the hold started.
 */
private suspend fun PointerInputScope.detectPlayerTaps(
    isEdge: (Offset) -> Boolean,
    isNearEdge: (Offset) -> Boolean,
    onTapWindowChange: (Boolean) -> Unit,
    onTapUp: (Offset) -> Unit,
    onSingleTapConfirmed: () -> Unit,
    onDoubleTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Boolean,
    onHoldMove: (Offset) -> Unit,
    onLongPressReleased: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val startsAtEdge = isEdge(down.position)

        val firstUp =
            if (startsAtEdge || isNearEdge(down.position)) {
                awaitStillUp(down)
            } else {
                try {
                    // While it waits for the hold, the press may drift as far as a seek needs (#2644);
                    // it only counts as a tap if it lifts within touch slop.
                    withTimeout(viewConfiguration.longPressTimeoutMillis) { awaitStillUp(down, SeekClaimTravel.toPx()) }
                        ?.takeIf { PlayerDragClaim.withinSlop(it.position - down.position, viewConfiguration.touchSlop) }
                } catch (_: PointerEventTimeoutCancellationException) {
                    if (onLongPress(down.position)) {
                        val holdStart = currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: down.position
                        try {
                            holdUntilAllUp(down.id) { position -> onHoldMove(position - holdStart) }
                        } finally {
                            onLongPressReleased()
                        }
                    }
                    return@awaitEachGesture
                }
            } ?: return@awaitEachGesture

        onTapUp(firstUp.position)
        if (startsAtEdge) return@awaitEachGesture

        onTapWindowChange(true)
        val secondUp =
            try {
                val secondDown =
                    withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                        awaitFirstDown(requireUnconsumed = false)
                    }
                secondDown?.takeUnless { isEdge(it.position) }?.let { awaitStillUp(it) }
            } finally {
                onTapWindowChange(false)
            }
        if (secondUp != null) onDoubleTap(secondUp.position) else onSingleTapConfirmed()
    }
}

/**
 * Holds a long press until every finger lifts. Each move is consumed on the Initial pass, before the
 * drag, zoom and player-sheet detectors see it, so a slide during the hold neither ends it nor seeks,
 * changes brightness or volume, or drags the sheet (#2185). [onMove] gets each new position of the
 * finger [heldId] while it stays down.
 */
private suspend fun AwaitPointerEventScope.holdUntilAllUp(
    heldId: PointerId,
    onMove: (Offset) -> Unit,
) {
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.firstOrNull { it.id == heldId && it.pressed && it.positionChanged() }?.let { onMove(it.position) }
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

/** The up of [down], or null once it moves past [slopPx], leaves the bounds or is consumed. */
private suspend fun AwaitPointerEventScope.awaitStillUp(
    down: PointerInputChange,
    slopPx: Float = viewConfiguration.touchSlop,
): PointerInputChange? {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return null
        if (change.changedToUp()) return change
        if (change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding)) return null
        if (!PlayerDragClaim.withinSlop(change.position - down.position, slopPx)) return null
    }
}
