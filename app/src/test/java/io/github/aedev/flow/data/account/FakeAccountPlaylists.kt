package io.github.aedev.flow.data.account

/** An account holding [playlists], which takes or refuses what is saved to it as [accepts] says and notes it in [added]. */
internal class FakeAccountPlaylists(
    private val playlists: List<AccountPlaylistChoice>,
) : AccountPlaylists {
    var accepts = true
    val added = mutableListOf<Pair<String, List<String>>>()

    override fun privacyLabel(privacy: PlaylistPrivacy): Int = 0

    override suspend fun choicesFor(
        videoId: String,
        music: Boolean,
    ): Result<List<AccountPlaylistChoice>> = Result.success(playlists)

    override suspend fun create(
        title: String,
        description: String,
        music: Boolean,
        videoIds: List<String>,
        privacy: PlaylistPrivacy,
    ): String? = title.takeIf { accepts }?.also { added += it to videoIds }

    override suspend fun setSaved(
        playlistId: String,
        videoId: String,
        saved: Boolean,
    ): Boolean = accepts

    override suspend fun addAll(
        playlistId: String,
        videoIds: List<String>,
    ): Boolean = accepts.also { if (it) added += playlistId to videoIds }
}
