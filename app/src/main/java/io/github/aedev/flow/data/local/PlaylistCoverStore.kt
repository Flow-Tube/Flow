package io.github.aedev.flow.data.local

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.profile.StoreScope
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** Playlist covers picked from the device, copied into the profile's library folder so they outlive the picker's grant. */
@Singleton
class PlaylistCoverStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Copies [image] in as [playlistId]'s cover and returns its file URI, or null when it can't be read. */
        suspend fun save(
            playlistId: String,
            image: Uri,
        ): String? =
            withContext(PerformanceDispatcher.diskIO) {
                val dir = dirFor(playlistId).apply { mkdirs() }
                // A new name each time, so an image loader never shows the previous cover from its cache.
                val file = File(dir, "cover-${System.currentTimeMillis()}")
                val copied =
                    runCatching {
                        context.contentResolver.openInputStream(image)?.use { input -> file.outputStream().use(input::copyTo) }
                    }.getOrNull() != null
                if (!copied) {
                    file.delete()
                    return@withContext null
                }
                dir.listFiles()?.filter { it != file }?.forEach(File::delete)
                Uri.fromFile(file).toString()
            }

        suspend fun delete(playlistId: String) {
            withContext(PerformanceDispatcher.diskIO) { dirFor(playlistId).deleteRecursively() }
        }

        /** Drops the covers of playlists that are no longer among [playlistIds]. */
        suspend fun deleteAllExcept(playlistIds: Collection<String>) {
            withContext(PerformanceDispatcher.diskIO) {
                val kept = playlistIds.mapTo(HashSet(), ::folderName)
                root().listFiles()?.filterNot { it.name in kept }?.forEach(File::deleteRecursively)
            }
        }

        private fun root(): File = ProfileFiles.file(context, StoreScope.PROFILE_LIBRARY, DIR)

        private fun folderName(playlistId: String): String = URLEncoder.encode(playlistId, Charsets.UTF_8.name())

        private fun dirFor(playlistId: String): File = File(root(), folderName(playlistId))

        companion object {
            private const val DIR = "playlist-covers"

            /** Whether [cover] is an image only this device has, which a backup must leave behind. */
            fun isOnDevice(cover: String?): Boolean = cover?.startsWith("file:") == true
        }
    }
