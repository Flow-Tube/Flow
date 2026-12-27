package io.github.aedev.flow.data.video.downloader.tags

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MetadataRetriever
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Reads a file's video track the way the player does, which on older Android knows more codecs than the platform. */
@OptIn(UnstableApi::class)
class VideoTrackReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** [path]'s video format, or null when it has none. Blocks while it reads the header, so call it off the main thread. */
        fun videoFormat(path: String): Format? =
            MetadataRetriever.Builder(context, MediaItem.fromUri(Uri.fromFile(File(path)))).build().use { retriever ->
                val groups = retriever.retrieveTrackGroups().get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                (0 until groups.length).map { groups[it].getFormat(0) }.firstOrNull { MimeTypes.isVideo(it.sampleMimeType) }
            }

        private companion object {
            const val READ_TIMEOUT_SECONDS = 10L
        }
    }
