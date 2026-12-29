package io.github.aedev.flow.auth.playlists

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import io.github.aedev.flow.auth.account.accountDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether each YouTube playlist Flow made on the account is a music or a video playlist, which YouTube does not say:
 * Flow's Library and Save sheets keep it under the kind it was made as, even before YouTube's lists show it. Also the
 * side each of the account's playlists last showed on while it held something, so an emptied one stays there. Kept in
 * no-backup storage that signing out deletes.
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
        private val sides =
            AccountRecordStore({ File(context.noBackupFilesDir, SIDES_FOLDER) }, MapSerializer(String.serializer(), Boolean.serializer()))

        /** The side each of [account]'s playlists last showed on while it held something: true for Music. */
        suspend fun shownAs(account: String): Map<String, Boolean> = sides.read(account).orEmpty()

        suspend fun rememberShown(
            account: String,
            shown: Map<String, Boolean>,
        ) = sides.write(account) { it.orEmpty() + shown }

        /** The kind of each playlist Flow made on [account]: true for music. */
        suspend fun madeAs(account: String): Map<String, Boolean> = lock.withLock { HashMap(loadedFor(account)) }

        suspend fun remember(
            account: String,
            kinds: Map<String, Boolean>,
        ) = lock.withLock {
            val map = loadedFor(account)
            map.putAll(kinds)
            write(account, map)
        }

        /** Whether Flow made [playlistId] on [account]. */
        suspend fun knows(
            account: String,
            playlistId: String,
        ): Boolean = playlistId in madeAs(account)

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
                withContext(Dispatchers.IO) {
                    folder.deleteRecursively()
                    File(context.noBackupFilesDir, SIDES_FOLDER).deleteRecursively()
                    File(context.noBackupFilesDir, LEGACY_FOLDER).deleteRecursively()
                }
            }

        private suspend fun loadedFor(account: String): MutableMap<String, Boolean> {
            loaded?.takeIf { it.first == account }?.let { return it.second }
            val map =
                withContext(Dispatchers.IO) {
                    File(context.noBackupFilesDir, LEGACY_FOLDER).deleteRecursively()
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

        private fun file(account: String): AtomicFile = AtomicFile(File(folder, accountDigest(account) + ".json"))

        private companion object {
            const val FOLDER = "account_playlists_made"
            const val SIDES_FOLDER = "account_playlist_sides"

            /** Held kinds judged from songs as well, which YouTube Music's own library now settles. */
            const val LEGACY_FOLDER = "account_playlist_kinds"
        }
    }
