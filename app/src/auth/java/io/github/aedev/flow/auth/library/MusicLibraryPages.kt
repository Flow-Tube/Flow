package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val MAX_PLAYLIST_PAGES = 5

/** A YouTube Music library page and the pages after it, as far as [MAX_PLAYLIST_PAGES]; null when the first failed. */
internal suspend fun YouTubeAccounts.musicLibraryPages(browseId: String): List<JsonObject>? {
    val pages = mutableListOf<JsonObject>()
    var fields = buildJsonObject { put("browseId", browseId) }
    repeat(MAX_PLAYLIST_PAGES) {
        val answer = call("browse", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
        val body = (answer as? SignedResult.Ok)?.body ?: return pages.takeIf { it.isNotEmpty() }
        pages += body
        val next = libraryContinuation(body) ?: return pages
        fields = buildJsonObject { put("continuation", next) }
    }
    return pages
}
