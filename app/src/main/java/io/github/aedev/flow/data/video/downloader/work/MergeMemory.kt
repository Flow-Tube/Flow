package io.github.aedev.flow.data.video.downloader.work

import coil3.ImageLoader
import dagger.Lazy
import javax.inject.Inject

/**
 * Whether the Java heap can hold the index of a download while its streams are joined (#3134).
 * Checked ahead of the merge because a nearly full heap can also crash any other thread.
 */
class MergeMemory
    @Inject
    constructor(
        private val imageLoader: Lazy<ImageLoader>,
    ) {
        /** Drops the images held in memory when [neededBytes] would not fit otherwise. */
        fun hasRoomFor(neededBytes: Long): Boolean {
            if (neededBytes <= freeHeapBytes()) return true
            imageLoader.get().memoryCache?.clear()
            Runtime.getRuntime().gc()
            return neededBytes <= freeHeapBytes()
        }

        private fun freeHeapBytes(): Long =
            Runtime.getRuntime().let {
                freeHeapBytes(
                    maxBytes = it.maxMemory(),
                    heldBytes = it.totalMemory(),
                    unusedBytes = it.freeMemory(),
                )
            }
    }

internal fun freeHeapBytes(
    maxBytes: Long,
    heldBytes: Long,
    unusedBytes: Long,
): Long = maxBytes - (heldBytes - unusedBytes)
