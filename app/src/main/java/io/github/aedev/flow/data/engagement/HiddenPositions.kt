package io.github.aedev.flow.data.engagement

import io.github.aedev.flow.data.model.Video

/**
 * Where videos the viewer hid sat in one list, so an Undo puts each back in its place. Only the
 * latest few are kept; an Undo comes within seconds of the hide it takes back. Reading a place
 * leaves it stored, so a state update that retries its lambda restores the same way twice.
 */
class HiddenPositions {
    private val positions = LinkedHashMap<String, Int>()

    /** [list] without [videoId], remembering where it was. */
    fun hide(
        list: List<Video>,
        videoId: String,
    ): List<Video> {
        val index = list.indexOfFirst { it.id == videoId }
        if (index < 0) return list
        positions.remove(videoId)
        positions[videoId] = index
        while (positions.size > KEPT) positions.remove(positions.keys.first())
        return list.filterNot { it.id == videoId }
    }

    /** [list] with [video] back where [hide] took it from; a list that never held it is left alone. */
    fun restore(
        list: List<Video>,
        video: Video,
    ): List<Video> {
        val index = positions[video.id] ?: return list
        if (list.any { it.id == video.id }) return list
        return list.toMutableList().apply { add(index.coerceAtMost(size), video) }
    }

    private companion object {
        const val KEPT = 16
    }
}
