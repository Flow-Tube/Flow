package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.LyricsBackdrop
import io.github.aedev.flow.ui.components.musicplayer.common.InPlaceLyricsSettings

/** Where the lyrics button shows lyrics in the player instead of opening the lyrics sheet. */
internal enum class InPlaceLyricsPlacement { NONE, COVER, BESIDE }

/**
 * A phone held sideways shows them beside the cover when that is on; otherwise a phone, upright or
 * sideways, shows them in the cover's place when that is on. Any background works.
 */
internal fun inPlaceLyricsPlacement(
    settings: InPlaceLyricsSettings,
    layout: MusicPlayerLayout,
): InPlaceLyricsPlacement =
    when {
        layout == MusicPlayerLayout.SPLIT && settings.besideInLandscape -> InPlaceLyricsPlacement.BESIDE
        settings.onCover && (layout == MusicPlayerLayout.COMPACT || layout == MusicPlayerLayout.SPLIT) -> InPlaceLyricsPlacement.COVER
        else -> InPlaceLyricsPlacement.NONE
    }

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
