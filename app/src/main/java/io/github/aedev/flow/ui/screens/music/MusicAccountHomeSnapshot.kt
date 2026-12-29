package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.MusicSection
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The signed-in account's music home as last shown, so the next open draws it before the network answers. */
@Serializable
internal data class MusicAccountHomeSnapshot(
    val lead: Int,
    val shelves: List<Shelf>,
) {
    @Serializable
    data class Shelf(
        val title: String,
        val label: String? = null,
        val thumbnailUrl: String? = null,
        val tracks: List<MusicTrack>,
    )

    val sections: List<MusicSection>
        get() = shelves.map { MusicSection(title = it.title, label = it.label, thumbnailUrl = it.thumbnailUrl, tracks = it.tracks) }

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        const val SHELVES = 8
        const val ITEMS = 24

        private val json = Json { ignoreUnknownKeys = true }

        /** The first [SHELVES] of [sections], each cut to [ITEMS]. */
        fun of(
            sections: List<MusicSection>,
            lead: Int,
        ) = MusicAccountHomeSnapshot(
            lead = lead.coerceAtMost(SHELVES),
            shelves = sections.take(SHELVES).map { Shelf(it.title, it.label, it.thumbnailUrl, it.tracks.take(ITEMS)) },
        )

        fun decode(body: String): MusicAccountHomeSnapshot? = runCatching { json.decodeFromString(serializer(), body) }.getOrNull()
    }
}
