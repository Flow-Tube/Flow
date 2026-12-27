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
 * With related videos off the pane shows the description (#3014), or the comments for a viewer who
 * opened them there and has not closed them since (#1022, #2659). A live stream has no comments to
 * show, so it keeps the description, with the chat one tap away but closed: an open chat column
 * polls (#1042).
 */
internal fun restingSidePane(
    liveChatAvailable: Boolean,
    liveChatOpen: Boolean,
    showRelatedVideos: Boolean,
    commentsEnabled: Boolean,
    commentsKeptOpen: Boolean,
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
                    if (commentsEnabled && commentsKeptOpen && !isLive) RestingPaneContent.COMMENTS else RestingPaneContent.DESCRIPTION,
                liveChatEntry = liveChatAvailable,
            )
        }
    }
