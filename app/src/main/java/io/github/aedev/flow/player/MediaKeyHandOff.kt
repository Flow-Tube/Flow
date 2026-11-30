package io.github.aedev.flow.player

import android.view.KeyEvent

/** What a media session holds when a media key reaches it. */
internal data class SessionLoad(
    val hasMedia: Boolean,
    val wantsToPlay: Boolean,
)

/**
 * Android gives a media key to the first of an app's sessions whose state matches whether the app's
 * audio is playing (AOSP `MediaSessionStack.findMediaButtonSession`). While music buffers nothing is
 * heard, so an idle or paused video session matches and takes the key. True when the key belongs to
 * [other] instead: it has something to play and [receiver] has nothing, or [other] is the one playing.
 */
internal fun keyBelongsToOther(
    receiver: SessionLoad,
    other: SessionLoad,
): Boolean = other.hasMedia && (!receiver.hasMedia || (other.wantsToPlay && !receiver.wantsToPlay))

internal enum class MediaKeyAction { PLAY, PAUSE, PLAY_PAUSE, NEXT, PREVIOUS }

internal fun mediaKeyAction(keyCode: Int): MediaKeyAction? =
    when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> MediaKeyAction.PLAY
        KeyEvent.KEYCODE_MEDIA_PAUSE -> MediaKeyAction.PAUSE
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> MediaKeyAction.PLAY_PAUSE
        KeyEvent.KEYCODE_MEDIA_NEXT -> MediaKeyAction.NEXT
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> MediaKeyAction.PREVIOUS
        else -> null
    }
