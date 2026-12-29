package io.github.aedev.flow.data.download

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.dao.DownloadDao
import io.github.aedev.flow.data.video.storage.DownloadFiles
import io.github.aedev.flow.di.DownloadCache
import io.github.aedev.flow.di.MusicCache
import io.github.aedev.flow.network.AppProxyManager
import io.github.aedev.flow.player.audio.LoudnessGain
import io.github.aedev.flow.player.datasource.GoogleVideoRequestPolicy
import io.github.aedev.flow.player.datasource.RefusedStreamRetryDataSource
import io.github.aedev.flow.player.datasource.StreamHostFallback
import io.github.aedev.flow.player.datasource.UnreachableHostRetryDataSource
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.player.error.StreamDenialKind
import io.github.aedev.flow.player.stream.AccountStreams
import io.github.aedev.flow.player.stream.ClientGateTracker
import io.github.aedev.flow.utils.MusicPlayerUtils
import io.github.aedev.flow.utils.potoken.WebPoTokenSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadUtil
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @DownloadCache private val downloadCache: SimpleCache,
        @MusicCache private val musicCache: SimpleCache,
        private val downloadDao: DownloadDao,
    ) {
        companion object {
            private const val TAG = "DownloadUtil"
            private const val CHUNK_LENGTH = 512 * 1024L // per stream request
            private val URL_RANGE_PARAM_REGEX = Regex("""([?&])range=\d+-\d*(&?)""")
        }

        private class ResolvedSong(
            val url: String,
            val userAgent: String,
            val expiresAtMs: Long,
            val record: CachedSongRecord,
        )

        private val songUrlCache = java.util.concurrent.ConcurrentHashMap<String, ResolvedSong>()

        // A downloaded or cached song plays without a resolve, so its gain comes from where the song was saved.
        private val savedGains = java.util.concurrent.ConcurrentHashMap<String, Float>()

        /** The gain saved with [videoId]'s song: known once its cached bytes are opened or [downloadedLoudnessGainDb] found one. */
        fun knownSavedLoudnessGainDb(videoId: String): Float? = savedGains[videoId]

        /** The gain saved with [videoId]'s finished song download, or null when it has none. */
        suspend fun downloadedLoudnessGainDb(videoId: String): Float? =
            savedGains[videoId]
                ?: withContext(Dispatchers.IO) { runCatching { downloadDao.completedAudioLoudnessGain(videoId) }.getOrNull() }
                    ?.also { savedGains[videoId] = it }

        private val streamHosts = StreamHostFallback.shared

        private val okHttpClient: OkHttpClient by lazy {
            AppProxyManager.buildLive(
                OkHttpClient
                    .Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS),
            )
        }

        /**
         * DataSource factory for PLAYBACK - reads from both caches.
         * Chain: downloadCache (read-only) -> musicCache (read-write) -> network
         */
        fun getPlayerDataSourceFactory(): androidx.media3.datasource.DataSource.Factory {
            val downloadCacheFactory =
                CacheDataSource
                    .Factory()
                    .setCache(downloadCache)
                    .setCacheWriteDataSinkFactory(null)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

            // A cache read that outlives its span (evicted meanwhile) still holds the music:// uri.
            val networkFactory =
                ResolvingDataSource.Factory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(okHttpClient))) { dataSpec ->
                    if (dataSpec.uri.scheme == LocalCopyDataSource.MUSIC_SCHEME) resolveStream(dataSpec) else dataSpec
                }

            val musicCacheFactory =
                CacheDataSource
                    .Factory()
                    .setCache(musicCache)
                    .setUpstreamDataSourceFactory(networkFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

            val cachedDataSourceFactory =
                downloadCacheFactory
                    .setUpstreamDataSourceFactory(musicCacheFactory)

            val resolvingFactory =
                ResolvingDataSource.Factory(cachedDataSourceFactory) { dataSpec ->
                    if (dataSpec.uri.scheme in setOf("file", "content", "android.resource")) {
                        return@Factory dataSpec
                    }

                    val mediaId = dataSpec.key ?: error("No media id (key) in dataSpec")

                    // A cache hit is bounded to the bytes actually held: an open-ended read would make
                    // the cache fetch the rest itself, and record the end of that fetch as the song's
                    // length. ChunkStitchingDataSource opens the next piece where this one stops.
                    try {
                        val span = downloadCache.cachedSpan(mediaId, dataSpec)
                        if (span > 0) {
                            Log.d(TAG, "[Player] Serving from downloadCache: $mediaId")
                            return@Factory dataSpec.subrange(0, span)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "[Player] downloadCache check error for $mediaId", e)
                        try {
                            downloadCache.removeResource(mediaId)
                        } catch (_: Exception) {
                        }
                    }

                    if (dataSpec.position == 0L) dropUnfinishable(mediaId)

                    try {
                        val span = musicCache.cachedSpan(mediaId, dataSpec)
                        if (span > 0) {
                            Log.d(TAG, "[Player] Serving from musicCache: $mediaId")
                            cachedSong(mediaId)?.loudnessGainDb?.let { savedGains[mediaId] = it }
                            return@Factory dataSpec.subrange(0, span)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "[Player] musicCache check error for $mediaId", e)
                    }

                    resolveStream(dataSpec)
                }
            val localFirst = LocalCopyDataSource.Factory(DefaultDataSource.Factory(context), resolvingFactory, ::downloadedSongUri)
            val refusalRetrying =
                RefusedStreamRetryDataSource.Factory(localFirst) { dataSpec, url ->
                    val mediaId = dataSpec.key
                    if (mediaId != null) onStreamRefused(mediaId, url)
                    mediaId != null
                }
            val unreachableRetrying =
                UnreachableHostRetryDataSource.Factory(refusalRetrying) { dataSpec, url ->
                    streamHosts.markUnreachable(url)
                    Log.w(TAG, "[Player] ${dataSpec.key} could not reach ${url.toUri().host}, trying another server")
                    dataSpec.key != null
                }
            return ChunkStitchingDataSource.Factory(unreachableRetrying)
        }

        private fun SimpleCache.cachedSpan(
            key: String,
            dataSpec: DataSpec,
        ): Long = getCachedLength(key, dataSpec.position, dataSpec.length).coerceAtLeast(0L)

        private fun resolveStream(dataSpec: DataSpec): DataSpec {
            val mediaId = dataSpec.key ?: error("No media id (key) in dataSpec")
            songUrlCache[mediaId]?.takeIf(::isReusable)?.let { song ->
                val routed = streamHosts.route(song.url)
                if (routed != null) {
                    Log.d(TAG, "[Player] Using cached URL for $mediaId")
                    recordSong(mediaId, song.record)
                    return buildPlaybackDataSpec(dataSpec, routed, song.userAgent)
                }
                // Every server this url names is unreachable from here; a fresh resolve may name others.
                songUrlCache.remove(mediaId)
            }

            var playbackData =
                runBlocking(Dispatchers.IO) {
                    MusicPlayerUtils.playerResponseForPlayback(mediaId)
                }.getOrThrow()

            val cachedFileId = cachedSong(mediaId)?.fileId
            var continued = streamToContinue(cachedFileId, playbackData.format, playbackData.audioFormats)
            if (continued == null && isAccountFile(cachedFileId)) {
                runBlocking(Dispatchers.IO) { MusicPlayerUtils.accountPlayback(mediaId) }?.let { account ->
                    playbackData = account
                    continued = streamToContinue(cachedFileId, account.format, account.audioFormats)
                }
            }
            val format = continued ?: throw SongFileGoneException(mediaId, fromAccount = isAccountFile(cachedFileId))
            if (format !== playbackData.format) Log.d(TAG, "[Player] $mediaId keeps its cached file $cachedFileId")

            val streamUrl = format.url ?: throw IOException("Audio format ${format.itag} of $mediaId has no url")
            val userAgent = playbackData.usedClient.userAgent
            val expiration = System.currentTimeMillis() + (playbackData.streamExpiresInSeconds - 60) * 1000L

            val record =
                CachedSongRecord(
                    fileId = format.fileId(),
                    loudnessGainDb = LoudnessGain.gainDb(playbackData.audioConfig, format.loudnessDb, format.trackAbsoluteLoudnessLkfs),
                    lengthBytes = format.contentLength?.takeIf { isAccountFile(format.fileId()) },
                )

            songUrlCache[mediaId] = ResolvedSong(streamUrl, userAgent, expiration, record)
            recordSong(mediaId, record)
            Log.d(TAG, "[Player] Resolved $mediaId via ${playbackData.usedClient.clientName}")
            if (AccountStreams.owns(streamUrl)) {
                val message = "music playing $mediaId itag=${format.itag} via ${playbackData.usedClient.clientName} account"
                Log.i(TAG, message)
                PlayerDiagnostics.logInfo(TAG, message)
            }

            return buildPlaybackDataSpec(dataSpec, streamHosts.route(streamUrl) ?: streamUrl, userAgent)
        }

        /** Drops a half-cached song only the account could finish when it can't be asked, rather than have it break off. */
        private fun dropUnfinishable(mediaId: String) {
            val song = cachedSong(mediaId)?.takeIf { isAccountFile(it.fileId) } ?: return
            val length = song.lengthBytes ?: return
            if (musicCache.isCached(mediaId, 0, length)) return
            if (runBlocking(Dispatchers.IO) { MusicPlayerUtils.mayAskAccount() }) return
            Log.d(TAG, "[Player] $mediaId is half cached from the account, which can't be asked now: starting over")
            songUrlCache.remove(mediaId)
            musicCache.removeResource(mediaId)
        }

        /** What [videoId] plays from: its download, else the file its cache holds, else what it would be streamed from now. */
        suspend fun songStream(videoId: String): SongStream? =
            withContext(Dispatchers.IO) {
                downloadedSongUri(videoId)?.let { file -> readSongFile(context, file)?.let { return@withContext it } }
                val playback = MusicPlayerUtils.playerResponseForPlayback(videoId).getOrNull()
                val cachedFileId = runCatching { cachedSong(videoId)?.fileId }.getOrNull()
                val stream = songStream(cachedFileId, playback?.format, playback?.audioFormats.orEmpty())
                if (stream?.mimeType != null || !isAccountFile(cachedFileId)) return@withContext stream
                MusicPlayerUtils.accountPlayback(videoId)?.let { songStream(cachedFileId, it.format, it.audioFormats) } ?: stream
            }

        private fun cachedSong(mediaId: String): CachedSongRecord? =
            musicCache
                .takeIf { it.getCachedSpans(mediaId).isNotEmpty() }
                ?.getContentMetadata(mediaId)
                ?.let(CachedSongRecord::from)

        private fun recordSong(
            mediaId: String,
            record: CachedSongRecord,
        ) {
            if (CachedSongRecord.from(musicCache.getContentMetadata(mediaId)) == record) return
            try {
                musicCache.applyContentMetadataMutations(mediaId, record.toMutations())
            } catch (e: Cache.CacheException) {
                Log.w(TAG, "[Player] Could not record what $mediaId was cached from", e)
            }
        }

        private fun onStreamRefused(
            mediaId: String,
            url: String,
        ) {
            val kind = ClientGateTracker.reportDenied(url)
            if (kind == StreamDenialKind.TOKEN_REJECTED) WebPoTokenSession.reportTokenRejected()
            songUrlCache.remove(mediaId)
            MusicPlayerUtils.forceRefreshForVideo(mediaId)
            Log.w(TAG, "[Player] $mediaId refused (${StreamDenialClassifier.clientOf(url)}, $kind), resolving a fresh url")
        }

        /** The saved file of a finished song download, while it is still there. */
        private fun downloadedSongUri(videoId: String): Uri? {
            val path =
                runCatching { downloadDao.completedAudioPathBlocking(videoId) }
                    .onFailure { Log.w(TAG, "[Player] download lookup failed for $videoId", it) }
                    .getOrNull()
                    ?.takeIf { DownloadFiles.exists(context, it) } ?: return null
            Log.d(TAG, "[Player] Playing the download of $videoId")
            return if (DownloadFiles.isDocument(path)) path.toUri() else Uri.fromFile(File(path))
        }

        // A url resolved before its client was demoted would stall the same way ~30 s in.
        private fun isReusable(song: ResolvedSong): Boolean =
            song.expiresAtMs > System.currentTimeMillis() &&
                !ClientGateTracker.isGated(StreamDenialClassifier.clientOf(song.url)) &&
                AccountStreams.isUsable(song.url)

        private fun buildPlaybackDataSpec(
            dataSpec: DataSpec,
            streamUrl: String,
            userAgent: String,
        ): DataSpec {
            val requestLength =
                when {
                    dataSpec.length > 0 -> dataSpec.length
                    dataSpec.length == C.LENGTH_UNSET.toLong() -> CHUNK_LENGTH
                    else -> CHUNK_LENGTH
                }

            val client = StreamDenialClassifier.clientOf(streamUrl)
            return dataSpec
                .buildUpon()
                .setUri(removeRangeParameter(streamUrl).toUri())
                .setHttpRequestHeaders(
                    GoogleVideoRequestPolicy.headers(client) + ("User-Agent" to GoogleVideoRequestPolicy.userAgent(client, userAgent)),
                ).setLength(requestLength)
                .build()
        }

        private fun removeRangeParameter(url: String): String {
            val withoutRange =
                URL_RANGE_PARAM_REGEX.replace(url) { match ->
                    val prefix = match.groupValues[1]
                    val hasTrailingParam = match.groupValues[2].isNotEmpty()
                    when {
                        prefix == "?" && hasTrailingParam -> "?"
                        prefix == "?" -> ""
                        hasTrailingParam -> "&"
                        else -> ""
                    }
                }
            return withoutRange.trimEnd('?', '&')
        }

        /**
         * Invalidate URL cache for a specific media ID.
         * Called during error recovery.
         */
        fun invalidateUrlCache(mediaId: String) {
            songUrlCache.remove(mediaId)
            Log.d(TAG, "Invalidated URL cache for $mediaId")
        }

        /**
         * Clear all URL cache entries.
         */
        fun clearUrlCache() {
            songUrlCache.clear()
            Log.d(TAG, "Cleared all URL cache entries")
        }

        /**
         * Aggressive cache clear for error recovery.
         * Clears URL cache, music cache, and triggers force refresh.
         */
        fun performAggressiveCacheClear(mediaId: String) {
            Log.d(TAG, "Performing aggressive cache clear for $mediaId")

            songUrlCache.remove(mediaId)

            try {
                musicCache.removeResource(mediaId)
            } catch (e: Exception) {
                Log.w(TAG, "Error clearing musicCache for $mediaId: ${e.message}")
            }

            MusicPlayerUtils.forceRefreshForVideo(mediaId)
        }
    }
