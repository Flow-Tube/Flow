package io.github.aedev.flow.data.lyrics

import com.google.gson.Gson
import io.github.aedev.flow.data.music.match.SongMatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/**
 * LyricsPlus provider, adapted from Metrolist.
 *
 * This source often has fuller word-level lyrics than LRCLib and can fill gaps
 * that BetterLyrics/SimpMusic miss. It picks the song itself, so the one it names is checked here.
 */
class LyricsPlusProvider(
    private val client: OkHttpClient,
) : LyricsProvider {
    override val name = "LyricsPlus"

    private val gson = Gson()

    private data class LyricsPlusResponse(
        val type: String? = null,
        val lyrics: List<LyricLine>? = null,
        val metadata: Metadata? = null,
    )

    private data class Metadata(
        val title: String? = null,
        val totalDuration: String? = null,
    )

    private data class LyricLine(
        val time: Long = 0,
        val duration: Long = 0,
        val text: String = "",
        val syllabus: List<LyricWord>? = null,
        val element: LineElement? = null,
    )

    private data class LineElement(
        val singer: String? = null,
    )

    private data class LyricWord(
        val time: Long = 0,
        val duration: Long = 0,
        val text: String = "",
        val isBackground: Boolean = false,
    )

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<List<LyricsEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                fetchLyricsPlus(title, SongMatching.cleanArtist(artist), duration, album)
                    ?: throw LyricsNotFoundException("LyricsPlus lyrics unavailable")
            }
        }

    private fun fetchLyricsPlus(
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): List<LyricsEntry>? {
        if (title.isBlank() || artist.isBlank()) return null

        val url =
            buildString {
                append(LYRICS_PLUS_BASE_URL)
                append("/v2/lyrics/get")
                append("?title=${title.urlEncoded()}")
                append("&artist=${artist.urlEncoded()}")
                if (duration > 0) append("&duration=$duration")
                if (!album.isNullOrBlank()) append("&album=${album.urlEncoded()}")
            }
        val body = executeGet(url) ?: return null
        val response = gson.fromJson(body, LyricsPlusResponse::class.java) ?: return null
        val found = response.metadata
        if (!isSameSong(title, duration, found?.title, found?.totalDuration)) return null
        return convertLyricsPlus(response)
    }

    private fun convertLyricsPlus(response: LyricsPlusResponse): List<LyricsEntry>? {
        val lines = response.lyrics?.takeIf { it.isNotEmpty() } ?: return null
        val isWordSync = response.type.equals("Word", ignoreCase = true)
        val result = mutableListOf<LyricsEntry>()

        for (line in lines) {
            val allWords = line.syllabus.orEmpty()
            val mainWords = allWords.filter { !it.isBackground }
            val bgWords = allWords.filter { it.isBackground }

            val mainText =
                when {
                    isWordSync && mainWords.isNotEmpty() -> buildText(mainWords)
                    mainWords.isEmpty() && bgWords.isNotEmpty() -> ""
                    else -> line.text.trim()
                }

            if (mainText.isNotBlank()) {
                result +=
                    LyricsEntry(
                        time = line.time,
                        text = mainText,
                        words = if (isWordSync) mainWords.toWordTimestamps() else null,
                        agent = line.element?.singer,
                        isBackground = false,
                    )
            }

            if (bgWords.isNotEmpty()) {
                val bgText = buildText(bgWords)
                if (bgText.isNotBlank()) {
                    result +=
                        LyricsEntry(
                            time = bgWords.minOf { it.time },
                            text = bgText,
                            words = if (isWordSync) bgWords.toWordTimestamps() else null,
                            agent = "bg",
                            isBackground = true,
                        )
                }
            }
        }

        return result.sorted().takeIf { it.isNotEmpty() }
    }

    private fun List<LyricWord>.toWordTimestamps(): List<WordTimestamp>? =
        filter { it.text.isNotBlank() }
            .map {
                WordTimestamp(
                    text = it.text.trim(),
                    startTime = it.time,
                    endTime = it.time + it.duration.coerceAtLeast(1),
                )
            }.takeIf { it.isNotEmpty() }

    private fun buildText(words: List<LyricWord>): String = words.joinToString("") { it.text }.trim()

    private fun executeGet(url: String): String? {
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json,text/plain,*/*")
                .build()

        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("LyricsPlus returned ${response.code}")
            return response.body?.string()?.takeIf { it.isNotBlank() }
        }
    }

    private fun String.urlEncoded(): String = URLEncoder.encode(this, "UTF-8")

    internal companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

        // The other public mirrors (atomix.one, prjktla.my.id, lyricsplus-seven.vercel.app) were
        // all down on 2026-10-19: no connection, 502 and DEPLOYMENT_DISABLED.
        private const val LYRICS_PLUS_BASE_URL = "https://lyricsplus.binimum.org"
        private const val SECONDS_PER_MINUTE = 60

        /** Some answers, mostly QQ Music's, name no song and can't be checked. */
        fun isSameSong(
            title: String,
            durationSeconds: Int,
            foundTitle: String?,
            foundDuration: String?,
        ): Boolean =
            foundTitle.isNullOrBlank() ||
                (
                    SongMatching.namesSameSong(title, foundTitle) &&
                        !SongMatching.isTooLong(durationSeconds, seconds(foundDuration))
                )

        /** "3:42.5" as whole seconds, or 0 when it is missing or no time at all. */
        private fun seconds(clock: String?): Int {
            val parts = clock.orEmpty().split(":").map { it.trim().toDoubleOrNull() ?: return 0 }
            return parts.fold(0.0) { total, part -> total * SECONDS_PER_MINUTE + part }.toInt()
        }
    }
}
