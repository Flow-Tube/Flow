package io.github.aedev.flow.data.music.moved

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** What both ids of a re-released song must agree on (#2306). */
internal data class SongFacts(
    val title: String,
    val artists: List<String>,
    val durationSeconds: Int,
)

/**
 * Whether the id YouTube Music moved a song to is the same recording. Strict, because a wrong
 * answer silently swaps a liked song for a remaster or a live cut: the title and an artist must
 * match after case and width folding, and the length within [MAX_DURATION_GAP_SECONDS]. The album
 * is not compared, since a re-release often moves the song from its single to the full album.
 */
internal object MovedSongMatch {
    const val MAX_DURATION_GAP_SECONDS = 2

    private val Whitespace = Regex("""\s+""")
    private val TopicSuffix = Regex("""\s+-\s+topic$""")

    fun isSameSong(
        old: SongFacts,
        new: SongFacts,
    ): Boolean {
        if (old.durationSeconds <= 0 || new.durationSeconds <= 0) return false
        if (abs(old.durationSeconds - new.durationSeconds) > MAX_DURATION_GAP_SECONDS) return false
        if (fold(old.title).isEmpty() || fold(old.title) != fold(new.title)) return false
        val oldArtists =
            old.artists
                .map(::artist)
                .filter(String::isNotEmpty)
                .toSet()
        val newArtists = new.artists.map(::artist).filter(String::isNotEmpty)
        val newNames = newArtists.toSet() + newArtists.joinToString(", ")
        return oldArtists.any { it in newNames }
    }

    private fun artist(name: String): String = fold(name).replace(TopicSuffix, "")

    private fun fold(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Whitespace, " ")
            .trim()

    /** The id a lookup for [askedId] points at, when it is another video. */
    fun movedTo(
        askedId: String,
        resolvedId: String?,
    ): String? = resolvedId?.takeIf { it != askedId && it.length == VIDEO_ID_LENGTH }

    private const val VIDEO_ID_LENGTH = 11
}
