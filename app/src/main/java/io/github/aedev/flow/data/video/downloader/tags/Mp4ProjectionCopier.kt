package io.github.aedev.flow.data.video.downloader.tags

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Keeps a 360° video 360° after the remux: reads the downloaded stream's projection and writes it into the MP4. */
@OptIn(UnstableApi::class)
class Mp4ProjectionCopier
    @Inject
    constructor(
        private val videoTracks: VideoTrackReader,
    ) {
        /** Whether [output] was marked as 360°. Blocks while it reads [videoPath]'s header, so call it off the main thread. */
        @Throws(IOException::class)
        fun copy(
            videoPath: String,
            output: File,
        ): Boolean {
            val format = videoTracks.videoFormat(videoPath) ?: return false
            val boxes = format.projectionData?.let { Mp4Projection.boxes(it, format.stereoMode) } ?: return false
            var added = false
            Mp4MoovFile.edit(output) { moov, headerSize ->
                Mp4Projection.addToVideoTrack(moov, headerSize, boxes)?.also { added = true }
            }
            return added
        }
    }
