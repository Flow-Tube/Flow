package io.github.aedev.flow.data.account

import androidx.annotation.StringRes

/** Who can see a playlist on YouTube. */
enum class PlaylistPrivacy {
    PUBLIC,
    UNLISTED,
    PRIVATE,
}

/** One of the account's own playlists, and whether the video in question is in it. */
data class AccountPlaylistChoice(
    val id: String,
    val title: String,
    val privacy: PlaylistPrivacy?,
    val containsVideo: Boolean,
)

/** The signed-in account's own playlists, for builds that can sign in. */
interface AccountPlaylists {
    /** The heading the playlists go under. */
    @get:StringRes
    val groupLabel: Int

    /** Shown in their place when they could not be read. */
    @get:StringRes
    val failedLabel: Int

    @StringRes
    fun privacyLabel(privacy: PlaylistPrivacy): Int

    /**
     * The account's playlists a video can be saved to, each marked with whether [videoId] is in it; null while nobody
     * is signed in.
     */
    suspend fun choicesFor(videoId: String): Result<List<AccountPlaylistChoice>>?

    /** Adds [videoId] to [playlistId] or takes it out; false when YouTube refused. */
    suspend fun setSaved(
        playlistId: String,
        videoId: String,
        saved: Boolean,
    ): Boolean
}
