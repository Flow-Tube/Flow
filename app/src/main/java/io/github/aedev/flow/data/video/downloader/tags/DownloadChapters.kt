package io.github.aedev.flow.data.video.downloader.tags

import io.github.aedev.flow.innertube.models.response.VideoChapter
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One chapter a download keeps, so the video can be navigated offline. */
@Serializable
data class DownloadChapter(
    val title: String,
    val startSeconds: Int,
)

/** The chapter list as a download stores it: in its request row and as one compact JSON tag in the file. */
object DownloadChapters {
    const val MAX_CHAPTERS = 300
    const val TITLE_MAX_CHARS = 120

    private val listSerializer = ListSerializer(DownloadChapter.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    /** The chapters worth keeping from [chapters]: titled, in start order, one per start, capped. */
    fun from(chapters: List<VideoChapter>): List<DownloadChapter> =
        chapters
            .filter { it.title.isNotBlank() && it.startTimeSeconds >= 0 }
            .sortedBy { it.startTimeSeconds }
            .distinctBy { it.startTimeSeconds }
            .take(MAX_CHAPTERS)
            .map { DownloadChapter(FlowTagFields.truncate(it.title.trim(), TITLE_MAX_CHARS), it.startTimeSeconds) }

    fun encode(chapters: List<DownloadChapter>): String = json.encodeToString(listSerializer, chapters)

    /** Empty when [raw] is missing or not a chapter list. */
    fun decode(raw: String?): List<DownloadChapter> =
        raw
            ?.let { runCatching { json.decodeFromString(listSerializer, it) }.getOrNull() }
            .orEmpty()
            .filter { it.title.isNotBlank() && it.startSeconds >= 0 }
}

fun List<DownloadChapter>.toVideoChapters(): List<VideoChapter> = map { VideoChapter(title = it.title, startTimeSeconds = it.startSeconds) }
