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

    /** Drops the removal of [videoId] from [playlistId] if it still waits for the network; it is not undone once sent. */
    suspend fun withdrawRemoval(
        playlistId: String,
        videoId: String,
    ) = Unit

    /** Whether the account's [playlistId] holds [videoId]; null when YouTube could not be asked. */
    suspend fun holds(
        playlistId: String,
        videoId: String,
    ): Boolean? = null

    /** Whether the account made [playlistId], so Flow can change it on YouTube. */
    suspend fun owns(playlistId: String): Boolean = false

    /** Renames the account's [playlistId] and sets its description, unless that is null; false when YouTube refused. */
    suspend fun edit(
        playlistId: String,
        title: String,
        description: String?,
    ): Boolean = false

    /** Deletes the account's [playlistId] on YouTube; false when YouTube refused. */
    suspend fun delete(playlistId: String): Boolean = false

    /** Takes [videoIds] out of the account's [playlistId]; false when YouTube refused. */
    suspend fun remove(
        playlistId: String,
        videoIds: Set<String>,
    ): Boolean = false

    /** Puts the account's [playlistId] in [order], by video id; false when YouTube refused. */
    suspend fun reorder(
        playlistId: String,
        order: List<String>,
    ): Boolean = false

    /**
     * Whether a playlist or album the account did not make is in its library, by [id]: a playlist id, or an album's
     * browse id; null when it cannot tell.
     */
    suspend fun isInLibrary(id: String): Boolean? = null

    /** Adds someone else's playlist, or an album by its [playlistId], to the account's library or takes it out. */
    suspend fun setInLibrary(
        playlistId: String,
        saved: Boolean,
    ): Boolean = false
}
