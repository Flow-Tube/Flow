package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.feed.HomeFeedback
import io.github.aedev.flow.auth.library.AccountHistory
import io.github.aedev.flow.auth.sync.setReminder
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/** Debug builds only: the account's own controls, checked on a phone. Every run puts back what it changed and says so. */
internal class AccountControlsProbe(
    private val accounts: YouTubeAccounts,
) {
    private val steps = mutableListOf<String>()

    private fun step(
        name: String,
        ok: Boolean,
        detail: Any?,
    ) {
        steps += """{"step":"$name","ok":$ok,"detail":${Json.encodeToString(detail.toString())}}"""
    }

    private fun result(): String = steps.joinToString(",", "[", "]")

    private suspend fun until(check: suspend () -> Boolean): Boolean {
        repeat(ATTEMPTS) {
            if (check()) return true
            delay(WAIT_MS)
        }
        return false
    }

    /** "Not interested" on the first video of the account's Home that offers it, then its undo. */
    suspend fun notInterestedRun(feedback: HomeFeedback): String {
        val page = YouTube.webGridBrowse("FEwhat_to_watch", personal = true, onBody = feedback::note).getOrNull()
        val ids =
            page
                ?.items
                .orEmpty()
                .filterIsInstance<FeedItem.VideoItem>()
                .map { it.video.id }
        step("home read", ids.isNotEmpty(), "${ids.size} videos")
        for (id in ids) {
            val sent = feedback.notInterested(id) ?: continue
            step("not interested taken", sent, id)
            step("undone", feedback.undo(id) == true, id)
            return result()
        }
        step("a card offers it", false, null)
        return result()
    }

    /** Pauses the account's history, reads it back, and resumes it; ends as it began. */
    suspend fun historyPauseRun(history: AccountHistory): String {
        history.read()
        val before = history.pausedFor(accounts.current?.let { "${it.authUser}|${it.identity.dataSyncId}" })
        step("state read", before == false, "paused: $before")
        if (before != false) return result()

        suspend fun readPaused(): Boolean {
            history.read()
            return history.isPaused()
        }
        try {
            step("pause sent", history.setPaused(true), null)
            step("YouTube says paused", until { readPaused() }, history.isPaused())
        } finally {
            step("resume sent", history.setPaused(false), null)
            step("YouTube says recording", until { !readPaused() }, !history.isPaused())
        }
        return result()
    }

    /** YouTube's reminder on the premiere [videoId], set and taken off. */
    suspend fun reminderRun(videoId: String): String {
        try {
            step("reminder set", accounts.setReminder(videoId, wanted = true), videoId)
        } finally {
            step("reminder removed", accounts.setReminder(videoId, wanted = false), videoId)
        }
        return result()
    }

    /** An empty playlist made unlisted, turned private, then deleted. */
    suspend fun privacyRun(playlists: AccountPlaylists): String {
        val id = playlists.create(CHECK_NAME, "", music = false, videoIds = emptyList(), privacy = PlaylistPrivacy.UNLISTED)
        step("made", id != null, id)
        id ?: return result()
        try {
            step("is unlisted", until { playlists.privacyOf(id) == PlaylistPrivacy.UNLISTED }, playlists.privacyOf(id))
            step("change taken", playlists.edit(id, CHECK_NAME, description = null, privacy = PlaylistPrivacy.PRIVATE), null)
            step("is private", until { playlists.privacyOf(id) == PlaylistPrivacy.PRIVATE }, playlists.privacyOf(id))
        } finally {
            step("deleted", playlists.delete(id), id)
        }
        return result()
    }

    private companion object {
        const val ATTEMPTS = 8
        const val WAIT_MS = 4_000L
        const val CHECK_NAME = "Flow visibility check"
    }
}
