package io.github.aedev.flow.data.music.artwork

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a listener chose for one song in place of the sources' order: a single [source], or null to keep its cover still. */
data class ArtworkChoice(
    val source: ArtworkSource?,
)

/** The choices by song id, oldest first, kept as one JSON object. A choice this version can't read is left out alone. */
internal object ArtworkChoices {
    const val MAX_SONGS = 500
    private const val STILL = "STILL"
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Stored(
        val source: String,
    )

    fun encode(choices: Map<String, ArtworkChoice>): String =
        json.encodeToString(choices.mapValues { (_, choice) -> Stored(choice.source?.name ?: STILL) })

    fun decode(raw: String?): Map<String, ArtworkChoice> {
        val stored = raw?.let { runCatching { json.decodeFromString<Map<String, Stored>>(it) }.getOrNull() }.orEmpty()
        return buildMap {
            stored.forEach { (songId, choice) ->
                val source = ArtworkSource.entries.firstOrNull { it.name == choice.source }
                if (source != null || choice.source == STILL) put(songId, ArtworkChoice(source))
            }
        }
    }

    /** [choices] with [songId]'s set to [choice], or cleared with null, and the oldest dropped past [MAX_SONGS]. */
    fun with(
        choices: Map<String, ArtworkChoice>,
        songId: String,
        choice: ArtworkChoice?,
    ): Map<String, ArtworkChoice> {
        val others = choices - songId
        return if (choice == null) others else newest(others + (songId to choice))
    }

    /** The backed-up choices under the current ones, which win. */
    fun merged(
        current: Map<String, ArtworkChoice>,
        restored: Map<String, ArtworkChoice>,
    ): Map<String, ArtworkChoice> = newest((restored - current.keys) + current)

    private fun newest(choices: Map<String, ArtworkChoice>): Map<String, ArtworkChoice> =
        choices.entries.drop((choices.size - MAX_SONGS).coerceAtLeast(0)).associate { it.key to it.value }
}
