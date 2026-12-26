package io.github.aedev.flow.ui.screens.player.state

internal enum class RestingPaneContent { LIVE_CHAT, RELATED, COMMENTS, DESCRIPTION }

/**
 * What the wide player's supporting pane shows while no sheet has taken it over, and whether a live
 * chat entry row sits above it. The related list carries its own entry row.
 */
internal data class RestingSidePane(
    val content: RestingPaneContent,
    val liveChatEntry: Boolean = false,
)

/**
 * With related videos off the pane shows comments rather than an empty column (#1022), until the
 * viewer closes them (#2659), and the description after that. A live stream has no comments to
 * show, so it goes straight to the description, with the chat one tap away but closed: an open chat
 * column polls (#1042).
 */
internal fun restingSidePane(
    liveChatAvailable: Boolean,
    liveChatOpen: Boolean,
    showRelatedVideos: Boolean,
    commentsEnabled: Boolean,
    commentsClosed: Boolean,
    isLive: Boolean,
): RestingSidePane =
    when {
        liveChatAvailable && liveChatOpen -> {
            RestingSidePane(RestingPaneContent.LIVE_CHAT)
        }

        showRelatedVideos -> {
            RestingSidePane(RestingPaneContent.RELATED)
        }

        else -> {
            RestingSidePane(
                content =
                    if (commentsEnabled && !commentsClosed && !isLive) RestingPaneContent.COMMENTS else RestingPaneContent.DESCRIPTION,
                liveChatEntry = liveChatAvailable,
            )
        }
    }
