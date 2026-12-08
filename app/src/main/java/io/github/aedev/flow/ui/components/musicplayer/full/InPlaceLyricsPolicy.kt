package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.LyricsBackdrop

/**
 * The lyrics button shows lyrics in the player, in the cover's place, only when the user turned that on and the
 * player is the phone column; any background works. Otherwise it opens the lyrics sheet.
 */
internal fun lyricsShowInPlace(
    enabled: Boolean,
    layout: MusicPlayerLayout,
): Boolean = enabled && (layout == MusicPlayerLayout.COMPACT || layout == MusicPlayerLayout.SPLIT)

/** Lyrics in place sync and scroll only while someone can see them: not collapsed, not under the sheet or the queue. */
internal fun inPlaceLyricsActive(
    expanded: Boolean,
    inPlace: Boolean,
    sheetOpen: Boolean,
    queueCovers: Boolean,
): Boolean = expanded && inPlace && !sheetOpen && !queueCovers

/** How far Immersive art fades behind lyrics on the cover: all the way into its ground, or under a scrim it shows through. */
internal fun inPlaceLyricsDim(backdrop: LyricsBackdrop): Float =
    when (backdrop) {
        LyricsBackdrop.HIDE_ART -> 1f
        LyricsBackdrop.DIM_ART -> DIMMED_ART
    }

/** Whether the motion loop still shows behind lyrics on the cover, and so has to keep playing. */
internal fun loopShowsUnderLyrics(
    immersive: Boolean,
    backdrop: LyricsBackdrop,
): Boolean = immersive && backdrop == LyricsBackdrop.DIM_ART

private const val DIMMED_ART = 0.6f
