package io.github.aedev.flow.data.playlist

/** Where a playlist card takes its colour from: the cover as is, the cover softened, or the theme alone. Stored by name. */
enum class PlaylistCardColour {
    ARTWORK,
    SOFT,
    THEME,
    ;

    companion object {
        fun fromStored(stored: String?): PlaylistCardColour = entries.firstOrNull { it.name == stored } ?: ARTWORK
    }
}
