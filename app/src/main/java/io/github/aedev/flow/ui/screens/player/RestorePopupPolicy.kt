package io.github.aedev.flow.ui.screens.player

/**
 * Closing the launch "Continue watching" mini player hides it for that video at that position only,
 * so the video keeps its progress and the popup comes back once the video has been watched further.
 */
internal object RestorePopupPolicy {
    fun dismissKey(
        videoId: String,
        positionMs: Long,
    ): String = "$videoId@$positionMs"

    fun isDismissed(
        dismissedKey: String?,
        videoId: String,
        positionMs: Long,
    ): Boolean = dismissedKey == dismissKey(videoId, positionMs)
}
