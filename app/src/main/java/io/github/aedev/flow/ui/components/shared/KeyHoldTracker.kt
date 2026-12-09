package io.github.aedev.flow.ui.components.shared

/** What a key event means for a key that can be held for speed. */
enum class KeyHoldStep {
    NONE,
    TOGGLE,
    START_HOLD,
    END_HOLD,
}

/**
 * Space and K, as on Flow Desktop: a tap toggles playback when the key comes up, and holding the key
 * until it repeats holds a faster speed until it comes up. The first repeat arrives after the
 * system's long-press delay, so a keyboard that sends no repeats keeps the tap only.
 */
class KeyHoldTracker {
    private var pressedKey: Int? = null
    private var longPressed = false

    var holding = false
        private set

    fun onDown(
        keyCode: Int,
        repeat: Boolean,
    ): KeyHoldStep {
        if (!repeat) {
            pressedKey = keyCode
            longPressed = false
            return KeyHoldStep.NONE
        }
        if (pressedKey != keyCode || longPressed) return KeyHoldStep.NONE
        longPressed = true
        return KeyHoldStep.START_HOLD
    }

    /** Records whether the hold [onDown] asked for actually started. */
    fun holdStarted(started: Boolean) {
        holding = started
    }

    /** Null when the press began somewhere else, so the key is not this tracker's. */
    fun onUp(keyCode: Int): KeyHoldStep? {
        if (pressedKey != keyCode) return null
        pressedKey = null
        return when {
            holding -> {
                holding = false
                KeyHoldStep.END_HOLD
            }

            longPressed -> {
                KeyHoldStep.NONE
            }

            else -> {
                KeyHoldStep.TOGGLE
            }
        }
    }

    /** The key's release will never arrive; true when a hold is running and must end. */
    fun cancel(): Boolean {
        val wasHolding = holding
        pressedKey = null
        longPressed = false
        holding = false
        return wasHolding
    }
}
