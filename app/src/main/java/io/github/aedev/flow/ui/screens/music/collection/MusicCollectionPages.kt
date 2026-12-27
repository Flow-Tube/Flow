package io.github.aedev.flow.ui.screens.music.collection

import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.PlaylistDetails

private const val MAX_PAGES = 60

/** This playlist with every page after the loaded ones; it keeps its token when a page fails to load. */
internal suspend fun PlaylistDetails.withEveryPage(): PlaylistDetails {
    var details = this
    var pages = 0
    while (pages < MAX_PAGES) {
        val token = details.continuation ?: break
        val (tracks, next) = YouTubeMusicService.fetchPlaylistContinuation(details.id, token) ?: break
        details = details.appending(tracks, next)
        pages++
    }
    return details
}
