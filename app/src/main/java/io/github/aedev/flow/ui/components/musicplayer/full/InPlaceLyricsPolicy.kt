package io.github.aedev.flow.ui.components.musicplayer.full

/**
 * The lyrics button shows lyrics in the player, in the cover's place, only when the user turned that on and the
 * player is the phone column; any background works. Otherwise it opens the lyrics sheet.
 */
internal fun lyricsShowInPlace(
    enabled: Boolean,
    layout: MusicPlayerLayout,
): Boolean = enabled && layout == MusicPlayerLayout.COMPACT

/** Lyrics in place sync and scroll only while someone can see them: not collapsed, not under the sheet or the queue. */
internal fun inPlaceLyricsActive(
    expanded: Boolean,
    inPlace: Boolean,
    sheetOpen: Boolean,
    queueCovers: Boolean,
): Boolean = expanded && inPlace && !sheetOpen && !queueCovers
