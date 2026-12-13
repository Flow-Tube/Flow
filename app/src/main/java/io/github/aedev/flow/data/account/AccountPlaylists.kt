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
    val thumbnailUrl: String = "",
)

/** The signed-in account's own playlists, for builds that can sign in. */
interface AccountPlaylists {
    @StringRes
    fun privacyLabel(privacy: PlaylistPrivacy): Int

    /**
     * The account's playlists a video can be saved to, each marked with whether [videoId] is in it; null while nobody
     * is signed in. A song's sheet ([music]) lists the music playlists, a video's the video ones.
     */
    suspend fun choicesFor(
        videoId: String,
        music: Boolean = false,
    ): Result<List<AccountPlaylistChoice>>?

    /** Makes a private playlist on the account holding [videoIds]: its id, or null when YouTube refused. */
    suspend fun create(
        title: String,
        description: String,
        music: Boolean,
        videoIds: List<String>,
    ): String? = null

    /** Adds [videoId] to [playlistId] or takes it out; false when YouTube refused. */
    suspend fun setSaved(
        playlistId: String,
        videoId: String,
        saved: Boolean,
    ): Boolean
}
