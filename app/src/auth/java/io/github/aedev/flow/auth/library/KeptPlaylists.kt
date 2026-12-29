package io.github.aedev.flow.auth.library

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.sync.apply.SyncChangeLedgerStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The account's own playlists that signing out saved in Flow, under their YouTube ids. The record outlives the sign-out,
 * so signing in to the same account again shows the playlists on YouTube instead of these copies.
 */
@Singleton
class KeptPlaylists
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val playlists: PlaylistRepository,
        private val syncLedger: SyncChangeLedgerStore,
    ) {
        private val store =
            AccountRecordStore({ File(context.noBackupFilesDir, FOLDER) }, MapSerializer(String.serializer(), Int.serializer()))

        /** The ids of the playlists kept from [account]. */
        suspend fun idsOf(account: String): Set<String> = store.read(account).orEmpty().keys

        /** Remembers Flow's copy of [account]'s [playlistId] as it is now, to tell later whether the viewer changed it. */
        suspend fun remember(
            account: String,
            playlistId: String,
        ) {
            val contents = contentsOf(playlistId) ?: return
            store.write(account) { it.orEmpty() + (playlistId to contents) }
        }

        /**
         * Gives way to [listed], the playlists [account] has on YouTube now: a copy the viewer did not change goes, and a
         * changed one becomes a playlist of Flow's own. One that device sync has seen stays, as removing it here would
         * remove it on the other devices too.
         */
        suspend fun release(
            account: String,
            listed: Set<String>,
        ) {
            val kept = store.read(account).orEmpty().filterKeys { it in listed }
            if (kept.isEmpty()) return
            val synced = syncLedger.load(SyncChangeLedgerStore.PLAYLISTS).entries.keys
            val released = mutableSetOf<String>()
            kept.entries.forEachIndexed { index, (id, contents) ->
                val entity = playlists.getPlaylistEntity(id) ?: return@forEachIndexed
                val fate = fateOf(isSynced = (entity.syncId ?: id) in synced, isChanged = contentsOf(id) != contents)
                if (fate == KeptFate.STAY) return@forEachIndexed
                if (fate == KeptFate.DETACH) detach(entity, System.currentTimeMillis() + index)
                playlists.deletePlaylist(id)
                released += id
            }
            if (released.isNotEmpty()) store.write(account) { it.orEmpty() - released }
        }

        private suspend fun detach(
            entity: PlaylistEntity,
            createdAt: Long,
        ) {
            val videos = playlists.getPlaylistVideosWithAddedAtFlow(entity.id).first()
            playlists.importPlaylist(entity.name, entity.description, videos, entity.isMusic, createdAt)
        }

        private suspend fun contentsOf(playlistId: String): Int? {
            val entity = playlists.getPlaylistEntity(playlistId) ?: return null
            return playlistContents(entity, playlists.getPlaylistVideosFlow(playlistId).first())
        }

        private companion object {
            const val FOLDER = "account_playlists_kept"
        }
    }

/** A hash of what the viewer can change in a playlist: its name, description, cover, library and videos in order. */
internal fun playlistContents(
    entity: PlaylistEntity,
    videos: List<Video>,
): Int = listOf(entity.name, entity.description, entity.customCover, entity.isMusic, videos.map { it.id }).hashCode()

/** What becomes of a kept copy once the account lists its playlist again. */
internal enum class KeptFate {
    /** Left as it is. */
    STAY,

    /** Copied to a playlist of Flow's own first, so the viewer's changes stay beside the account's playlist. */
    DETACH,

    /** Removed: the account's playlist shows instead. */
    GO,
}

internal fun fateOf(
    isSynced: Boolean,
    isChanged: Boolean,
): KeptFate =
    when {
        isSynced -> KeptFate.STAY
        isChanged -> KeptFate.DETACH
        else -> KeptFate.GO
    }
