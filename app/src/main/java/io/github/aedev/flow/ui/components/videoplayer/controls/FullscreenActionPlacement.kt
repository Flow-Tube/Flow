package io.github.aedev.flow.ui.components.videoplayer.controls

/**
 * Which surface carries each fullscreen action. Comments and live chat move into the action row
 * while it is on, so no button shows twice; with the row off the pill row and the top bar are
 * exactly as before.
 */
internal data class FullscreenActionPlacement(
    val showRow: Boolean,
    val rowShowsComments: Boolean,
    val rowShowsLiveChat: Boolean,
    val pillShowsComments: Boolean,
    val topBarShowsLiveChat: Boolean,
)

internal fun fullscreenActionPlacement(
    rowEnabled: Boolean,
    isFullscreen: Boolean,
    isPortraitFullscreen: Boolean,
    commentsButtonEnabled: Boolean,
    isCommentsAvailable: Boolean,
    isLiveChatAvailable: Boolean,
    isChatPanelOpen: Boolean,
): FullscreenActionPlacement {
    val rowActive = rowEnabled && isFullscreen
    val commentsReady = commentsButtonEnabled && isCommentsAvailable
    return FullscreenActionPlacement(
        showRow = rowActive && !isChatPanelOpen,
        rowShowsComments = rowActive && commentsReady,
        rowShowsLiveChat = rowActive && isLiveChatAvailable,
        pillShowsComments = !rowActive && commentsReady && isFullscreen && !isPortraitFullscreen,
        topBarShowsLiveChat = !rowActive && isLiveChatAvailable && isFullscreen,
    )
}
