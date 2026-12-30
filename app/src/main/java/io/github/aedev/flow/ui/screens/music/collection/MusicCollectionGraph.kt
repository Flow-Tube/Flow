package io.github.aedev.flow.ui.screens.music.collection

import android.util.Log
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.data.recommendation.music.graph.MusicGraphStore

private const val TAG = "MusicCollectionGraph"

/** Albums and curated playlists teach the music graph, once per page. */
internal class MusicCollectionGraph(
    private val musicGraph: MusicGraphStore,
    private val collectionId: String,
) {
    private var recorded = false

    suspend fun record(details: PlaylistDetails) {
        if (recorded) return
        recorded = true
        runCatching {
            when {
                collectionId.startsWith("MPREb") -> musicGraph.recordAlbum(details)
                !collectionId.startsWith("RD") && !collectionId.startsWith("OLAK") -> musicGraph.recordPlaylist(details)
            }
        }.onFailure { Log.w(TAG, "Music graph write failed for $collectionId", it) }
    }
}
