package io.github.aedev.flow.data.video.downloader.work

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MetadataRetriever
import io.github.aedev.flow.utils.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * The last check before a download is called finished: the file opens, carries the tracks it
 * should, and runs about as long as the video. A download that fails it is never shown as done.
 */
@Singleton
class DownloadValidator
    @Inject
    constructor() {
        @OptIn(UnstableApi::class)
        suspend fun hasTextTrack(
            context: Context,
            file: File,
        ): Boolean =
            withTimeoutOrNull(TEXT_TRACK_TIMEOUT_MS) {
                MetadataRetriever.Builder(context, MediaItem.fromUri(Uri.fromFile(file))).build().use { retriever ->
                    val groups = retriever.retrieveTrackGroups().await()
                    (0 until groups.length).any { groups[it].type == C.TRACK_TYPE_TEXT }
                }
            } ?: false

        fun isPlayable(
            file: File,
            expectVideo: Boolean,
            expectedDurationMs: Long,
        ): Boolean {
            val extractor = MediaExtractor()
            return try {
                extractor.setDataSource(file.absolutePath)
                val tracks = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                val mimes = tracks.mapNotNull { it.getString(MediaFormat.KEY_MIME) }
                val hasAudio = mimes.any { it.startsWith("audio/") }
                val hasVideo = mimes.any { it.startsWith("video/") }
                val durationUs =
                    tracks.maxOfOrNull { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) else 0L } ?: 0L
                val playable = hasAudio && (hasVideo || !expectVideo) && durationMatches(durationUs / 1000L, expectedDurationMs)
                if (!playable) {
                    Log.w(TAG, "Rejected ${file.name}: tracks=$mimes durationMs=${durationUs / 1000L} expectedMs=$expectedDurationMs")
                }
                playable
            } catch (e: Exception) {
                Log.w(TAG, "Unreadable download ${file.name}", e)
                false
            } finally {
                extractor.release()
            }
        }

        internal companion object {
            private const val TAG = "DownloadValidator"
            private const val TOLERANCE_MS = 5_000L
            private const val TEXT_TRACK_TIMEOUT_MS = 5_000L

            /** An unknown expectation passes; otherwise within 5 s or 5 %, whichever is looser. */
            fun durationMatches(
                actualMs: Long,
                expectedMs: Long,
            ): Boolean {
                if (expectedMs <= 0L) return true
                if (actualMs <= 0L) return false
                return abs(actualMs - expectedMs) <= maxOf(TOLERANCE_MS, expectedMs / 20)
            }
        }
    }
