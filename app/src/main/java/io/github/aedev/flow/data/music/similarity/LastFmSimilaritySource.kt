package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.scrobble.Scrobbler
import javax.inject.Inject
import javax.inject.Singleton

/** Last.fm reads with the build's key or the viewer's own; no sign-in is needed. */
@Singleton
class LastFmSimilaritySource
    @Inject
    constructor(
        private val scrobbler: Scrobbler,
    ) : SimilaritySource {
        override suspend fun isAvailable(): Boolean = scrobbler.lastFmDataUsable()

        override suspend fun similarTracks(
            artist: String,
            title: String,
            limit: Int,
        ): Result<List<Pair<String, String>>> = scrobbler.similarTracks(artist, title, limit)

        override suspend fun similarArtists(
            artist: String,
            limit: Int,
        ): Result<List<String>> = scrobbler.similarArtists(artist, limit)

        override suspend fun artistFacts(artist: String): Result<ArtistFacts?> =
            scrobbler.artistInfo(artist).map { ArtistFacts(listeners = it.listeners, playCount = it.playCount) }
    }
