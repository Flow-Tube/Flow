package io.github.aedev.flow.data.local

import io.github.aedev.flow.utils.YouTubeLink
import io.github.aedev.flow.utils.parseYouTubeLink

private val VideoId = Regex("[A-Za-z0-9_-]{11}")

/**
 * The videos one line of a playlist file names: a video id in its first column, as Takeout writes it,
 * or YouTube links. Anything else, such as a header, names none.
 */
internal fun playlistVideoIds(line: String): List<String> {
    val text = line.trim().removePrefix("\uFEFF")
    (parseYouTubeLink(text) as? YouTubeLink.VideoList)?.let { return it.ids }
    val columns = text.split(',').map { it.trim().trim('"') }
    columns.first().takeIf(VideoId::matches)?.let { return listOf(it) }
    return columns.mapNotNull { column ->
        when (val link = parseYouTubeLink(column)) {
            is YouTubeLink.Video -> link.id
            is YouTubeLink.Short -> link.id
            else -> null
        }
    }
}
