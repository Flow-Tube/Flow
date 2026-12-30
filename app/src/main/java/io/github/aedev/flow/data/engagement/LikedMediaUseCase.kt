package io.github.aedev.flow.data.engagement

import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.toMusicTrack
import io.github.aedev.flow.data.scrobble.Scrobbler
import java.util.Optional
import javax.inject.Inject
import io.github.aedev.flow.data.music.PlaylistRepository as MusicLibrary

/**
 * Likes and unlikes from the Liked videos and Liked music pages. A liked song is also kept in the
 * music library's favorites, which the music recommendations read, so both change together.
 */
class LikedMediaUseCase
    @Inject
    constructor(
        private val likes: LikedVideosRepository,
        private val musicLibrary: MusicLibrary,
        private val scrobbler: Scrobbler,
        accountActions: Optional<AccountActions> = Optional.empty(),
    ) {
        private val account = accountActions.orElse(null)

        /**
         * Unlikes [videoIds], on the signed-in account too, where a like Flow itself does not hold can be ([music] when
         * they come from a list of songs); the result is what [restore] needs to undo it.
         */
        suspend fun unlike(
            videoIds: Collection<String>,
            music: Boolean = false,
        ): List<LikedVideoInfo> {
            val taken = likes.takeLikes(videoIds)
            taken.filter { it.isMusic }.forEach {
                musicLibrary.removeFromFavorites(it.videoId)
                scrobbler.onLikeChanged(it.toMusicTrack(), liked = false)
            }
            val songs = taken.filter { it.isMusic }.mapTo(HashSet()) { it.videoId }
            val online = videoIds.filterNot(LocalMediaIds::isLocal)
            if (online.isNotEmpty()) account?.onLikesChanged(online.associateWith { music || it in songs }, liked = false)
            return taken
        }

        suspend fun restore(taken: List<LikedVideoInfo>) {
            likes.restoreLikes(taken)
            taken.filter { it.isMusic }.map { it.toMusicTrack() }.forEach {
                musicLibrary.addToFavorites(it)
                scrobbler.onLikeChanged(it, liked = true)
            }
            if (taken.isNotEmpty()) account?.onLikesChanged(taken.associate { it.videoId to it.isMusic }, liked = true)
        }
    }
