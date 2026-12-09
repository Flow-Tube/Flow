package io.github.aedev.flow.ui.components.shared

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration

/** What a player does for a key on a physical keyboard. */
sealed interface MediaKeyAction {
    data object TogglePlayback : MediaKeyAction

    data object Play : MediaKeyAction

    data object Pause : MediaKeyAction

    data object SeekBack : MediaKeyAction

    data object SeekForward : MediaKeyAction

    data object VolumeUp : MediaKeyAction

    data object VolumeDown : MediaKeyAction

    data object ToggleFullscreen : MediaKeyAction

    data object ExitFullscreen : MediaKeyAction

    data object ToggleCaptions : MediaKeyAction

    data object Next : MediaKeyAction

    data object Previous : MediaKeyAction

    data object SpeedUp : MediaKeyAction

    data object SpeedDown : MediaKeyAction

    data object SaveFrame : MediaKeyAction

    /** Tab: move focus into the page's list, such as the related videos. */
    data object FocusList : MediaKeyAction

    /** Jump to [tenths] × 10 % of the video. */
    data class JumpTo(
        val tenths: Int,
    ) : MediaKeyAction

    /** Held keys repeat only the actions that step a value; a held Space must not flicker play and pause. */
    val repeats: Boolean
        get() = this is SeekBack || this is SeekForward || this is VolumeUp || this is VolumeDown || this is SpeedUp || this is SpeedDown
}

/**
 * The keys Flow Desktop and YouTube use, and the media keys from [MediaButton]. Other keys held
 * with Ctrl, Alt or Meta stay with the system. With [arrowsNavigate] the arrows are left to focus,
 * as on a TV, where they are the remote's D-pad.
 */
object MediaKeyMapper {
    private val ARROW_KEYS =
        setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)

    fun map(
        keyCode: Int,
        shift: Boolean,
        otherModifier: Boolean,
        arrowsNavigate: Boolean = false,
    ): MediaKeyAction? {
        MediaButton.forKeyCode(keyCode)?.let { return it.toAction() }
        if (otherModifier) return null
        if (arrowsNavigate && keyCode in ARROW_KEYS) return null
        if (shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_N -> MediaKeyAction.Next
                KeyEvent.KEYCODE_P -> MediaKeyAction.Previous
                KeyEvent.KEYCODE_PERIOD -> MediaKeyAction.SpeedUp
                KeyEvent.KEYCODE_COMMA -> MediaKeyAction.SpeedDown
                KeyEvent.KEYCODE_S -> MediaKeyAction.SaveFrame
                else -> null
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K -> MediaKeyAction.TogglePlayback
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J -> MediaKeyAction.SeekBack
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_L -> MediaKeyAction.SeekForward
            KeyEvent.KEYCODE_DPAD_UP -> MediaKeyAction.VolumeUp
            KeyEvent.KEYCODE_DPAD_DOWN -> MediaKeyAction.VolumeDown
            KeyEvent.KEYCODE_F -> MediaKeyAction.ToggleFullscreen
            KeyEvent.KEYCODE_ESCAPE -> MediaKeyAction.ExitFullscreen
            KeyEvent.KEYCODE_C -> MediaKeyAction.ToggleCaptions
            KeyEvent.KEYCODE_TAB -> MediaKeyAction.FocusList
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> MediaKeyAction.JumpTo(keyCode - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> MediaKeyAction.JumpTo(keyCode - KeyEvent.KEYCODE_NUMPAD_0)
            else -> null
        }
    }

    /** Space and K toggle on release and hold for speed, when the player offers a hold. */
    fun holdsForSpeed(keyCode: Int): Boolean = keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_K

    private fun MediaButton.toAction(): MediaKeyAction =
        when (this) {
            MediaButton.TOGGLE -> MediaKeyAction.TogglePlayback
            MediaButton.PLAY -> MediaKeyAction.Play
            MediaButton.PAUSE -> MediaKeyAction.Pause
            MediaButton.SEEK_BACK -> MediaKeyAction.SeekBack
            MediaButton.SEEK_FORWARD -> MediaKeyAction.SeekForward
            MediaButton.NEXT -> MediaKeyAction.Next
            MediaButton.PREVIOUS -> MediaKeyAction.Previous
        }
}

/**
 * A tap clears Compose focus, and on a keyboard with a mouse that would silence the shortcuts after
 * every click. Once every pointer is up, focus goes back to the shortcut target. Consumed events
 * count too, since the player's own taps consume theirs.
 */
private fun Modifier.refocusAfterTouch(focusRequester: FocusRequester): Modifier =
    pointerInput(focusRequester) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
            focusRequester.requestFocus()
        }
    }

/** The next preset in [options] above or below [current], or null at either end. */
fun stepPlaybackSpeed(
    options: List<Float>,
    current: Float,
    faster: Boolean,
): Float? = if (faster) options.firstOrNull { it > current + SPEED_EPSILON } else options.lastOrNull { it < current - SPEED_EPSILON }

private const val SPEED_EPSILON = 0.001f

/**
 * Runs [onAction] for the keys of a physical keyboard while [enabled] and a hardware keyboard is
 * attached or has typed. Compose sends a key only into the focused subtree and nothing in a player
 * holds focus on a touch screen, so this takes focus when it turns on, as a bare focus target that
 * TalkBack skips.
 * Keys reach it after the focused child, so a focused button or text field keeps its own, and an
 * action [onAction] reports as not applied falls through.
 *
 * With [onHold], Space and K follow [KeyHoldTracker]: [onHold] gets true when a hold should start and
 * reports whether it did, and false when it ends. Without it they toggle as soon as they go down.
 */
@Composable
fun Modifier.mediaKeyboardShortcuts(
    enabled: Boolean,
    onHold: ((Boolean) -> Boolean)? = null,
    onAction: (MediaKeyAction) -> Boolean,
): Modifier {
    val configuration = LocalConfiguration.current
    val reportedKeyboard =
        configuration.keyboard == Configuration.KEYBOARD_QWERTY &&
            configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val keyboard = LocalHardwareKeyboard.current
    val active = enabled && (reportedKeyboard || keyboard.inUse)
    // A remote already moves focus between the player's buttons, so the keys only bubble up to here.
    val dpad = LocalDpadNavigation.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(active, dpad) {
        if (active && !dpad) focusRequester.requestFocus()
    }
    DisposableEffect(keyboard, active, dpad) {
        val remove = if (active && !dpad) keyboard.addShortcutTarget { focusRequester.requestFocus(FocusDirection.Enter) } else null
        onDispose { remove?.invoke() }
    }
    val currentOnHold by rememberUpdatedState(onHold)
    val holdTracker = remember { KeyHoldTracker() }
    DisposableEffect(active) {
        onDispose { if (holdTracker.cancel()) currentOnHold?.invoke(false) }
    }
    if (!active) return this
    val target = if (dpad) this else focusRequester(focusRequester).focusTarget().refocusAfterTouch(focusRequester)
    return target
        .onKeyEvent { event ->
            val action =
                MediaKeyMapper.map(
                    keyCode = event.key.nativeKeyCode,
                    shift = event.isShiftPressed,
                    otherModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
                    arrowsNavigate = dpad,
                ) ?: return@onKeyEvent false
            val hold = currentOnHold
            val keyCode = event.key.nativeKeyCode
            if (hold != null && action == MediaKeyAction.TogglePlayback && MediaKeyMapper.holdsForSpeed(keyCode)) {
                return@onKeyEvent when (event.type) {
                    KeyEventType.KeyDown -> {
                        val step = holdTracker.onDown(keyCode, repeat = event.nativeKeyEvent.repeatCount > 0)
                        if (step == KeyHoldStep.START_HOLD) holdTracker.holdStarted(hold(true))
                        true
                    }

                    KeyEventType.KeyUp -> {
                        when (holdTracker.onUp(keyCode)) {
                            KeyHoldStep.TOGGLE -> {
                                onAction(action)
                            }

                            KeyHoldStep.END_HOLD -> {
                                hold(false)
                                true
                            }

                            KeyHoldStep.NONE, KeyHoldStep.START_HOLD -> {
                                true
                            }

                            null -> {
                                false
                            }
                        }
                    }

                    else -> {
                        false
                    }
                }
            }
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount > 0 && !action.repeats) true else onAction(action)
                }

                else -> {
                    false
                }
            }
        }
}
