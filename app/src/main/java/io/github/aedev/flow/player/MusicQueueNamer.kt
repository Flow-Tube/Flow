package io.github.aedev.flow.player

import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.playlist.PlaylistTrackDetails
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Looks up the queued songs that have no title, as a playlist imported from Google Takeout stores
 * them, and hands their details to the player. Each id is asked once while the app runs.
 */
@Singleton
class MusicQueueNamer
    @Inject
    constructor(
        private val details: PlaylistTrackDetails,
    ) {
        private val asked = HashSet<String>()

        suspend fun run() {
            EnhancedMusicPlayerManager.queue
                .map { queue -> queue.filter { it.title.isEmpty() && !LocalMediaIds.isLocal(it.videoId) }.map { it.videoId } }
                .distinctUntilChanged()
                .collect { untitled ->
                    val fresh = untitled.filter(asked::add)
                    if (fresh.isEmpty()) return@collect
                    val found = details.tracks(fresh)
                    if (found.isNotEmpty()) EnhancedMusicPlayerManager.nameUntitled(found)
                }
        }
    }
