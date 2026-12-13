package io.github.aedev.flow.auth.playlists

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether each of the account's YouTube playlists is a music or a video playlist, which YouTube does not say: a song's
 * Save sheet lists the music ones and a video's the video ones, as Flow's own playlists are split. A playlist made in
 * Flow is what it was made as; any other is judged once from its first songs and remembered, in no-backup storage that
 * signing out deletes.
 */
@Singleton
class AccountPlaylistKinds
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val lock = Mutex()
        private var loaded: Pair<String, MutableMap<String, Boolean>>? = null
        private val folder: File get() = File(context.noBackupFilesDir, FOLDER)

        /** The kind of each of [playlistIds] that is known or can be judged now: true for music. Unknown ones are left out. */
        suspend fun of(
            account: String,
            playlistIds: Collection<String>,
            read: suspend (String) -> List<SongItem>? = { id -> YouTube.playlist(id).getOrNull()?.songs },
        ): Map<String, Boolean> {
            val known = kinds(account)
            val unknown = playlistIds.filterNot { it in known }
            if (unknown.isNotEmpty()) {
                val judged =
                    coroutineScope {
                        unknown
                            .map { id -> async(PerformanceDispatcher.networkIO) { id to read(id)?.let(::isMusic) } }
                            .awaitAll()
                    }
                val found = judged.mapNotNull { (id, music) -> music?.let { id to it } }.toMap()
                if (found.isNotEmpty()) remember(account, found)
            }
            val all = kinds(account)
            return playlistIds.mapNotNull { id -> all[id]?.let { id to it } }.toMap()
        }

        suspend fun remember(
            account: String,
            kinds: Map<String, Boolean>,
        ) = lock.withLock {
            val map = loadedFor(account)
            map.putAll(kinds)
            write(account, map)
        }

        /**
         * Whether [playlistId] is known as one of the account's own: made in Flow, or listed among those a video can be
         * saved to, which YouTube offers only for playlists the account made.
         */
        suspend fun knows(
            account: String,
            playlistId: String,
        ): Boolean = playlistId in kinds(account)

        suspend fun forget(
            account: String,
            playlistId: String,
        ) = lock.withLock {
            val map = loadedFor(account)
            if (map.remove(playlistId) != null) write(account, map)
        }

        suspend fun clear() =
            lock.withLock {
                loaded = null
                withContext(Dispatchers.IO) { folder.deleteRecursively() }
            }

        private suspend fun kinds(account: String): Map<String, Boolean> = lock.withLock { HashMap(loadedFor(account)) }

        private suspend fun loadedFor(account: String): MutableMap<String, Boolean> {
            loaded?.takeIf { it.first == account }?.let { return it.second }
            val map =
                withContext(Dispatchers.IO) {
                    val file = file(account)
                    if (!file.baseFile.exists()) return@withContext null
                    try {
                        Json.decodeFromString<Map<String, Boolean>>(file.readFully().decodeToString())
                    } catch (_: Exception) {
                        null
                    }
                }.orEmpty().toMutableMap()
            loaded = account to map
            return map
        }

        private suspend fun write(
            account: String,
            map: Map<String, Boolean>,
        ) = withContext(Dispatchers.IO) {
            val file = file(account)
            folder.mkdirs()
            folder.listFiles()?.filter { it.name != file.baseFile.name }?.forEach(File::delete)
            val out =
                try {
                    file.startWrite()
                } catch (_: IOException) {
                    return@withContext
                }
            try {
                out.write(Json.encodeToString(map).encodeToByteArray())
                file.finishWrite(out)
            } catch (_: IOException) {
                file.failWrite(out)
            }
        }

        private fun file(account: String): AtomicFile {
            val digest = MessageDigest.getInstance("SHA-256").digest(account.encodeToByteArray())
            return AtomicFile(File(folder, digest.joinToString("") { "%02x".format(it) } + ".json"))
        }

        private companion object {
            const val FOLDER = "account_playlist_kinds"
        }
    }

/** The song kinds YouTube Music marks a music item with; a plain upload carries none, or a user-video one. */
private val MusicTypes =
    setOf(MUSIC_VIDEO_TYPE_ATV, MUSIC_VIDEO_TYPE_OMV, "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC", "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK")

/**
 * A playlist is a music playlist when at least half its first songs are songs, official music videos or uploaded
 * tracks; null for an empty one, which says nothing yet.
 */
internal fun isMusic(songs: List<SongItem>): Boolean? {
    if (songs.isEmpty()) return null
    val music = songs.count { it.musicVideoType in MusicTypes }
    return music * 2 >= songs.size
}
