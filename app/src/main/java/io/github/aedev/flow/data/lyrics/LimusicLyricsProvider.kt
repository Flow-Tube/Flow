// This implementation was based on metrolist's (https://github.com/MetrolistGroup/Metrolist)
package io.github.aedev.flow.data.lyrics

import io.github.aedev.flow.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Limusic: community lyrics kept per YouTube video, so a hit can't belong to another song. Lines
 * come word-timed, line-timed or plain, with backing vocals and singers marked.
 */
class LimusicLyricsProvider(
    private val client: OkHttpClient,
) : LyricsProvider {
    override val name = NAME

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<List<LyricsEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!VIDEO_ID.matches(id)) throw LyricsNotFoundException("Limusic knows YouTube videos only")
                val request =
                    Request
                        .Builder()
                        .url("$LYRICS_URL$id")
                        .header("User-Agent", "Flow/${BuildConfig.VERSION_NAME}")
                        .header("Accept", "application/json")
                        .build()
                val body =
                    client.newCall(request).execute().use { response ->
                        when {
                            response.isSuccessful -> response.body.string()
                            response.code == 404 -> null
                            else -> throw IOException("Limusic returned ${response.code}")
                        }
                    }
                body?.let { parse(it, id) }?.ifEmpty { null } ?: throw LyricsNotFoundException("No Limusic lyrics")
            }
        }

    @Serializable
    private data class Lyrics(
        @SerialName("video_id") val videoId: String? = null,
        val instrumental: Boolean = false,
        val lines: List<Line> = emptyList(),
    )

    @Serializable
    private data class Line(
        val text: String = "",
        @SerialName("time_ms") val start: Long? = null,
        val words: List<Word>? = null,
        val agent: String? = null,
        val romanized: String? = null,
    )

    @Serializable
    private data class Word(
        val text: String,
        @SerialName("start_ms") val start: Long,
        @SerialName("end_ms") val end: Long,
        val bg: Boolean = false,
    )

    internal companion object {
        const val NAME = "Limusic"
        private const val LYRICS_URL = "https://lyrics.limusic.app/v1/lyrics/"
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * [body]'s lines for [videoId]; empty when it answers for another video, marks the song
         * instrumental, or has no lines. Backing vocals sung over a line become a background line
         * of their own, as Apple's TTML gives them. With no timing at all the lyrics are plain text.
         */
        fun parse(
            body: String,
            videoId: String,
        ): List<LyricsEntry> {
            val lyrics = json.decodeFromString<Lyrics>(body)
            if (lyrics.videoId != videoId || lyrics.instrumental) return emptyList()
            val lines = lyrics.lines.filter { it.text.isNotBlank() || !it.words.isNullOrEmpty() }
            if (lines.isEmpty()) return emptyList()
            if (lines.all { it.start == null && it.words.isNullOrEmpty() }) {
                return listOf(LyricsEntry(time = 0L, text = lines.joinToString("\n") { it.text.trim() }))
            }
            return lines.flatMap(::entries).sortedBy { it.time }
        }

        private fun entries(line: Line): List<LyricsEntry> {
            val romanization = line.romanized?.trim()?.ifBlank { null }
            val parts = line.words.orEmpty()
            if (parts.isEmpty()) {
                val start = line.start ?: return emptyList()
                return listOf(LyricsEntry(time = start, text = line.text.trim(), agent = line.agent, romanization = romanization))
            }
            val (backing, lead) = parts.partition { it.bg }
            val leadWords = joinWords(lead)
            val backingWords = joinWords(backing)
            if (leadWords.isEmpty()) return listOfNotNull(background(backingWords, romanization))
            val main =
                LyricsEntry(
                    time = line.start ?: leadWords.first().startTime,
                    text = leadWords.joinToString(" ") { it.text },
                    words = leadWords,
                    agent = line.agent,
                    romanization = romanization,
                )
            return listOfNotNull(main, background(backingWords, null))
        }

        private fun background(
            words: List<WordTimestamp>,
            romanization: String?,
        ): LyricsEntry? =
            words.firstOrNull()?.let { first ->
                LyricsEntry(
                    time = first.startTime,
                    text = words.joinToString(" ") { it.text },
                    words = words,
                    agent = BACKGROUND_AGENT,
                    isBackground = true,
                    romanization = romanization,
                )
            }

        /** Limusic splits a word into timed parts and ends each word's last part with its space. */
        private fun joinWords(parts: List<Word>): List<WordTimestamp> {
            val words = mutableListOf<WordTimestamp>()
            var text = StringBuilder()
            var start = 0L
            var end = 0L
            for (part in parts) {
                if (text.isEmpty()) {
                    start = part.start
                    end = part.end
                }
                text.append(part.text)
                end = maxOf(end, part.end)
                if (part.text.endsWith(' ')) {
                    text
                        .toString()
                        .trim()
                        .takeIf(String::isNotEmpty)
                        ?.let { words += WordTimestamp(it, start, end) }
                    text = StringBuilder()
                }
            }
            text
                .toString()
                .trim()
                .takeIf(String::isNotEmpty)
                ?.let { words += WordTimestamp(it, start, end) }
            return words
        }

        private const val BACKGROUND_AGENT = "bg"
    }
}
