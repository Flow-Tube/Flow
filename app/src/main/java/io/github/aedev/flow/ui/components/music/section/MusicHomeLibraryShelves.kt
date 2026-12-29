package io.github.aedev.flow.ui.components.music.section

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.mergedCount
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.model.MusicPlaylist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.podcast.ContinueEpisode
import io.github.aedev.flow.ui.components.music.header.MusicSectionAction

/** The viewer's own playlists and music subscriptions, and the sections they chose to hide. */
@Immutable
class MusicHomeLibrary(
    val playlists: List<MusicPlaylist> = emptyList(),
    val likedMusic: MusicPlaylist? = null,
    /** The signed-in account's YouTube Music library songs, beside Liked music. */
    val librarySongs: MusicPlaylist? = null,
    val subscriptions: List<ArtistDetails> = emptyList(),
    val hidden: Set<MusicHomeShelf> = emptySet(),
    val onPlaylistClick: (String) -> Unit = {},
    val onAllPlaylistsClick: () -> Unit = {},
    val onAllSubscriptionsClick: () -> Unit = {},
    val discovery: List<MusicTrack> = emptyList(),
    val onDiscoveryShown: () -> Unit = {},
    val podcasts: List<MusicPlaylist> = emptyList(),
    val continueEpisodes: List<ContinueEpisode> = emptyList(),
)

internal fun LazyListScope.yourLibrary(
    library: MusicHomeLibrary,
    onArtistClick: (String) -> Unit,
) {
    if (yourPlaylists(library.likedMusic, library.playlists, library.hidden, library.librarySongs).isNotEmpty()) {
        item(key = "your_playlists", contentType = MusicShelfContentType.Collections) {
            val likedTitle = stringResource(R.string.liked_music_playlist)
            MusicCollectionShelf(
                title = stringResource(R.string.music_home_your_playlists),
                collections =
                    yourPlaylists(library.likedMusic?.copy(title = likedTitle), library.playlists, library.hidden, library.librarySongs),
                keyNamespace = "your_playlists",
                onCollectionClick = { library.onPlaylistClick(it.id) },
                onCollectionMenu = { library.onPlaylistClick(it.id) },
                action = MusicSectionAction.Navigate(library.onAllPlaylistsClick),
                collectionSubtitle = { stringResource(R.string.tracks_count_template, it.trackCount) },
            )
        }
    }
    if (MusicHomeShelf.YOUR_SUBSCRIPTIONS !in library.hidden && library.subscriptions.isNotEmpty()) {
        item(key = "your_subscriptions", contentType = MusicShelfContentType.Artists) {
            MusicArtistShelf(
                title = stringResource(R.string.music_home_your_subscriptions),
                artists = library.subscriptions,
                key = { "your_subscriptions:${it.channelId}" },
                name = { it.name },
                thumbnailUrl = { it.thumbnailUrl },
                onArtistClick = { onArtistClick(it.channelId) },
                action = MusicSectionAction.Navigate(library.onAllSubscriptionsClick),
            )
        }
    }
}

/**
 * The Your playlists shelf: the Liked music card first while it has songs and its switch is on, then
 * the playlists. Hiding Your playlists hides the card with it.
 */
internal fun yourPlaylists(
    likedMusic: MusicPlaylist?,
    playlists: List<MusicPlaylist>,
    hidden: Set<MusicHomeShelf>,
    librarySongs: MusicPlaylist? = null,
): List<MusicPlaylist> {
    if (MusicHomeShelf.YOUR_PLAYLISTS in hidden) return emptyList()
    val card = likedMusic?.takeIf { MusicHomeShelf.LIKED_MUSIC !in hidden }
    return listOfNotNull(card, librarySongs) + playlists
}

/**
 * The Liked music card for [liked], newest first, with the signed-in account's liked songs Flow does not hold: its
 * cover and song count, or null with no likes. The screen names it.
 */
internal fun likedMusicCard(
    liked: List<LikedVideoInfo>,
    account: AccountListRead = AccountListRead(),
): MusicPlaylist? {
    val own = liked.mapTo(HashSet()) { it.videoId }
    val accountOnly = account.videos.filterNot { it.id in own }
    val count = mergedCount(liked.size + accountOnly.size, account)
    if (count == 0) return null
    return MusicPlaylist(
        id = PlaylistRepository.LIKED_MUSIC_ID,
        title = "",
        thumbnailUrl = liked.firstOrNull()?.thumbnail ?: accountOnly.firstOrNull()?.thumbnailUrl.orEmpty(),
        trackCount = count,
    )
}

/** Asks for its songs only once it is scrolled to, and draws nothing until they arrive. */
internal fun LazyListScope.similarDiscovery(
    library: MusicHomeLibrary,
    downloaded: Set<String>,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
) {
    if (MusicHomeShelf.LASTFM_DISCOVER in library.hidden) return
    item(key = "lastfm_discover", contentType = MusicShelfContentType.Discovery) {
        LaunchedEffect(Unit) { library.onDiscoveryShown() }
        val tracks = library.discovery
        if (tracks.isNotEmpty()) {
            val title = stringResource(R.string.music_home_similar_discover)
            MusicTrackCardShelf(
                title = title,
                tracks = tracks,
                keyNamespace = "lastfm_discover",
                downloadedTrackIds = downloaded,
                onTrackClick = { onSongClick(it, tracks, title) },
                onTrackMenu = onTrackMenu,
            )
        }
    }
}
