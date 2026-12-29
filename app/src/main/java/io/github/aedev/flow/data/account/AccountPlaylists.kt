package io.github.aedev.flow.data.account

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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

    /** Whether an account is signed in, so a new playlist would go to it. */
    val isSignedIn: Flow<Boolean> get() = flowOf(false)

    /** Makes a playlist on the account holding [videoIds]: its id, or null when YouTube refused. */
    suspend fun create(
        title: String,
        description: String,
        music: Boolean,
        videoIds: List<String>,
        privacy: PlaylistPrivacy = PlaylistPrivacy.PRIVATE,
    ): String? = null

    /** Who can see the account's own [playlistId]; null when YouTube did not say. */
    suspend fun privacyOf(playlistId: String): PlaylistPrivacy? = null

    /** Adds [videoId] to [playlistId] or takes it out; false when YouTube refused. */
    suspend fun setSaved(
        playlistId: String,
        videoId: String,
        saved: Boolean,
    ): Boolean

    /** Adds [videoIds] to the account's [playlistId] in their order, bar those it already holds; false when YouTube refused. */
    suspend fun addAll(
        playlistId: String,
        videoIds: List<String>,
    ): Boolean = false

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

    /** Renames the account's [playlistId] and sets its description and [privacy], unless null; false when YouTube refused. */
    suspend fun edit(
        playlistId: String,
        title: String,
        description: String?,
        privacy: PlaylistPrivacy? = null,
    ): Boolean = false

    /** Whether others with its invite link can add to the account's [playlistId]; null when YouTube did not say. */
    suspend fun isCollaborative(playlistId: String): Boolean? = null

    /** Lets others add to the account's [playlistId], or stops it and removes them; false when YouTube refused. */
    suspend fun setCollaborative(
        playlistId: String,
        collaborative: Boolean,
    ): Boolean = false

    /** A new link that lets whoever opens it add to the account's [playlistId]; null when YouTube gave none. */
    suspend fun inviteLink(playlistId: String): String? = null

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
