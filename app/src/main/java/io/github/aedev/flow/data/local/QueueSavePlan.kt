package io.github.aedev.flow.data.local

import io.github.aedev.flow.data.music.model.MusicTrack

/** What a queue save holds, kept after each write so the periodic save can tell what the disk already has. */
internal data class QueueSaveMark(
    val queueSize: Int,
    val queueHash: Int,
    val automixSize: Int,
    val automixHash: Int,
    val currentIndex: Int,
    val currentPosition: Long,
    val currentTrackId: String?,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
) {
    fun sameTracksAs(other: QueueSaveMark): Boolean =
        queueSize == other.queueSize &&
            queueHash == other.queueHash &&
            automixSize == other.automixSize &&
            automixHash == other.automixHash

    companion object {
        fun of(
            queue: List<MusicTrack>,
            automix: List<MusicTrack>,
            currentIndex: Int,
            currentPosition: Long,
            currentTrackId: String?,
            shuffleEnabled: Boolean,
            repeatMode: Int,
        ) = QueueSaveMark(
            queueSize = queue.size,
            queueHash = queue.hashCode(),
            automixSize = automix.size,
            automixHash = automix.hashCode(),
            currentIndex = currentIndex,
            currentPosition = currentPosition,
            currentTrackId = currentTrackId,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
        )
    }
}

internal enum class QueueSavePlan {
    /** The disk already holds exactly this. */
    SKIP,

    /** The same tracks, so only where playback stands is written and the tracks are not encoded again. */
    PLAYBACK_ONLY,

    FULL,
}

/** What the periodic save has to write, given what the last write [onDisk] put there; null when that is not known. */
internal fun planQueueSave(
    onDisk: QueueSaveMark?,
    current: QueueSaveMark,
): QueueSavePlan =
    when {
        onDisk == null -> QueueSavePlan.FULL
        onDisk == current -> QueueSavePlan.SKIP
        onDisk.sameTracksAs(current) -> QueueSavePlan.PLAYBACK_ONLY
        else -> QueueSavePlan.FULL
    }
