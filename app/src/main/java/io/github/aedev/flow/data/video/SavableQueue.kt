package io.github.aedev.flow.data.video

import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video

/** The queue as a playlist can hold it: each video once, without files that exist only on this phone. */
internal fun savableQueue(queue: List<Video>): List<Video> = queue.filterNot { LocalMediaIds.isLocal(it.id) }.distinctBy(Video::id)
