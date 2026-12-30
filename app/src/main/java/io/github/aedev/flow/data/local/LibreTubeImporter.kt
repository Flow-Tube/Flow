package io.github.aedev.flow.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.local.entity.VideoEntity
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Imports subscriptions, playlists and watch history from a LibreTube backup, one JSON file holding all three. */
internal class LibreTubeImporter(
    private val context: Context,
    private val database: AppDatabase,
    private val viewHistory: ViewHistory,
    private val subscriptions: SubscriptionRepository,
    private val channelAvatar: suspend (String) -> String,
    private val learnFromHistory: suspend (Collection<VideoHistoryEntry>) -> Unit,
) {
    /**
     * Import subscriptions from a LibreTube backup file (JSON).
     *
     * LibreTube native backup format:
     *   { "format": "Piped", "version": 1, "subscriptions": [{channelId, name, avatar}, ...], ... }
     *
     * Avatars are usually included in the backup; fetching is only done when a stored URL is absent.
     */
    suspend fun importSubscriptions(
        uri: Uri,
        onProgress: ((current: Int, total: Int) -> Unit)? = null,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val subscriptionsToImport = mutableListOf<ChannelSubscription>()
                val semaphore = Semaphore(5)

                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val jsonString = inputStream.bufferedReader().use { it.readText() }
                    val jsonObject = org.json.JSONObject(jsonString)

                    if (jsonObject.has("subscriptions")) {
                        val array = jsonObject.getJSONArray("subscriptions")
                        for (i in 0 until array.length()) {
                            val item = array.getJSONObject(i)

                            // LibreTube native: { channelId, name, avatar }
                            val channelId = item.optString("channelId")
                            val name = item.optString("name", "")
                            val avatar = item.optString("avatar", "")

                            if (channelId.isNotEmpty()) {
                                subscriptionsToImport.add(
                                    ChannelSubscription(
                                        channelId = channelId,
                                        channelName = name,
                                        channelThumbnail = avatar,
                                        subscribedAt = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                    }
                }

                val total = subscriptionsToImport.size
                val completed = AtomicInteger(0)
                onProgress?.invoke(0, total)

                val finalSubs = mutableListOf<ChannelSubscription>()
                supervisorScope {
                    subscriptionsToImport.chunked(25).forEach { batch ->
                        finalSubs +=
                            batch
                                .map { sub ->
                                    async(Dispatchers.IO) {
                                        semaphore.withPermit {
                                            val result =
                                                if (sub.channelThumbnail.isEmpty()) {
                                                    try {
                                                        sub.copy(channelThumbnail = channelAvatar(sub.channelId))
                                                    } catch (e: Exception) {
                                                        sub
                                                    }
                                                } else {
                                                    sub
                                                }
                                            onProgress?.invoke(completed.incrementAndGet(), total)
                                            result
                                        }
                                    }
                                }.awaitAll()
                    }
                }

                subscriptions.subscribeAll(finalSubs)

                // V9.2: Seed recommendation engine from imported subscriptions
                val ltChannelNames = finalSubs.map { it.channelName }.filter { it.isNotEmpty() }
                if (ltChannelNames.isNotEmpty()) {
                    try {
                        FlowNeuroEngine.bootstrapFromSubscriptions(context, ltChannelNames)
                    } catch (e: Exception) {
                    }
                }

                Result.success(finalSubs.size)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun importPlaylists(
        uri: Uri,
        onProgress: ((current: Int, total: Int) -> Unit)? = null,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val jsonString =
                    context.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    } ?: return@withContext Result.failure(Exception("Could not read file"))

                val root = org.json.JSONObject(jsonString)
                var importedCount = 0

                if (root.has("localPlaylists")) {
                    val localPlaylists = root.getJSONArray("localPlaylists")
                    val total = localPlaylists.length()
                    for (i in 0 until total) {
                        onProgress?.invoke(i, total)
                        val entry = localPlaylists.getJSONObject(i)
                        val playlistObj = entry.optJSONObject("playlist") ?: continue
                        val name = playlistObj.optString("name", "Imported Playlist")
                        val videosArray = entry.optJSONArray("videos") ?: continue

                        if (videosArray.length() == 0) continue

                        val videoIds = mutableListOf<String>()
                        val titleMap = mutableMapOf<String, String>()
                        val thumbMap = mutableMapOf<String, String>()
                        val durationMap = mutableMapOf<String, Int>()

                        for (j in 0 until videosArray.length()) {
                            val v = videosArray.getJSONObject(j)
                            val videoId = v.optString("videoId")
                            if (videoId.isNotBlank()) {
                                videoIds.add(videoId)
                                v.optString("title").takeIf { it.isNotBlank() }?.let { titleMap[videoId] = it }
                                v.optString("thumbnailUrl").takeIf { it.isNotBlank() }?.let { thumbMap[videoId] = it }
                                val dur = v.optInt("duration", 0)
                                if (dur > 0) durationMap[videoId] = dur
                            }
                        }

                        if (videoIds.isEmpty()) continue

                        val playlistId = "libretube_local_${i}_${System.currentTimeMillis()}"
                        val firstThumb =
                            thumbMap[videoIds.first()]
                                ?: ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoIds.first())

                        database.withTransaction {
                            database.playlistDao().insertPlaylist(
                                PlaylistEntity(
                                    id = playlistId,
                                    name = name,
                                    description = "Imported from LibreTube",
                                    thumbnailUrl = firstThumb,
                                    isPrivate = false,
                                    createdAt = System.currentTimeMillis(),
                                    isMusic = false,
                                    isUserCreated = true,
                                ),
                            )
                            videoIds.forEachIndexed { index, videoId ->
                                database.videoDao().insertVideoOrIgnore(
                                    VideoEntity(
                                        id = videoId,
                                        title = titleMap[videoId] ?: "",
                                        channelName = "",
                                        channelId = "",
                                        thumbnailUrl =
                                            thumbMap[videoId]
                                                ?: ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoId),
                                        duration = durationMap[videoId] ?: 0,
                                        viewCount = 0L,
                                        uploadDate = "",
                                        description = "",
                                        channelThumbnailUrl = "",
                                        isMusic = false,
                                    ),
                                )
                                database.playlistDao().insertPlaylistVideoCrossRef(
                                    PlaylistVideoCrossRef(
                                        playlistId = playlistId,
                                        videoId = videoId,
                                        position = index.toLong(),
                                    ),
                                )
                            }
                        }
                        importedCount += videoIds.size
                    }
                }

                // ── playlists (Piped format) ──
                if (root.has("playlists")) {
                    val pipedPlaylists = root.getJSONArray("playlists")
                    for (i in 0 until pipedPlaylists.length()) {
                        val entry = pipedPlaylists.getJSONObject(i)
                        val name = entry.optString("name", "Imported Playlist")
                        val videosArray = entry.optJSONArray("videos") ?: continue

                        val videoIds = mutableListOf<String>()
                        for (j in 0 until videosArray.length()) {
                            val url = videosArray.getString(j)
                            val videoId = extractYouTubeVideoId(url)
                            if (videoId != null) videoIds.add(videoId)
                        }

                        if (videoIds.isEmpty()) continue

                        val playlistId = "libretube_piped_${i}_${System.currentTimeMillis()}"
                        val firstThumb = ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoIds.first())

                        database.withTransaction {
                            database.playlistDao().insertPlaylist(
                                PlaylistEntity(
                                    id = playlistId,
                                    name = name,
                                    description = "Imported from LibreTube",
                                    thumbnailUrl = firstThumb,
                                    isPrivate = false,
                                    createdAt = System.currentTimeMillis(),
                                    isMusic = false,
                                    isUserCreated = true,
                                ),
                            )
                            videoIds.forEachIndexed { index, videoId ->
                                database.videoDao().insertVideoOrIgnore(
                                    VideoEntity(
                                        id = videoId,
                                        title = "",
                                        channelName = "",
                                        channelId = "",
                                        thumbnailUrl = ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoId),
                                        duration = 0,
                                        viewCount = 0L,
                                        uploadDate = "",
                                        description = "",
                                        channelThumbnailUrl = "",
                                        isMusic = false,
                                    ),
                                )
                                database.playlistDao().insertPlaylistVideoCrossRef(
                                    PlaylistVideoCrossRef(
                                        playlistId = playlistId,
                                        videoId = videoId,
                                        position = index.toLong(),
                                    ),
                                )
                            }
                        }
                        importedCount += videoIds.size
                    }
                }

                if (importedCount == 0) return@withContext Result.failure(Exception("no_content"))
                Result.success(importedCount)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** A video already in Flow's history keeps its own entry and position. */
    suspend fun importHistory(uri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val newest = (viewHistory.oldestTimestamp() ?: System.currentTimeMillis()) - 1
                val entries =
                    context.contentResolver.openInputStream(uri)?.use { LibreTubeHistory.read(it, newest) }
                        ?: return@withContext Result.failure(IOException("Could not read file"))
                if (entries.isEmpty()) return@withContext Result.failure(Exception("no_entries"))

                viewHistory.bulkSaveHistoryEntries(entries)
                runCatching { learnFromHistory(entries) }.onFailure { if (it is CancellationException) throw it }
                Result.success(entries.size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SerializationException) {
                Result.failure(Exception("invalid_format"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
