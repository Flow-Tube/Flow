package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.annotation.StringRes
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.LYRICS_ALIGN_CENTER
import io.github.aedev.flow.data.local.LYRICS_ALIGN_LEFT
import io.github.aedev.flow.data.local.LYRICS_ALIGN_RIGHT
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import io.github.aedev.flow.data.local.LyricsBackgroundStyle
import io.github.aedev.flow.data.local.LyricsColour
import io.github.aedev.flow.data.local.LyricsGlow

@StringRes
internal fun lyricsAnimationLabel(style: LyricsAnimationStyle): Int =
    when (style) {
        LyricsAnimationStyle.CADENCE -> R.string.lyrics_animation_cadence
        LyricsAnimationStyle.FERMATA -> R.string.lyrics_animation_fermata
        LyricsAnimationStyle.VIBRATO -> R.string.lyrics_animation_vibrato
        LyricsAnimationStyle.MARCATO -> R.string.lyrics_animation_marcato
        LyricsAnimationStyle.LEGATO -> R.string.lyrics_animation_legato
        LyricsAnimationStyle.PIZZICATO -> R.string.lyrics_animation_pizzicato
        LyricsAnimationStyle.CLASSIC -> R.string.lyrics_animation_classic
        LyricsAnimationStyle.CALM -> R.string.lyrics_animation_calm
        LyricsAnimationStyle.APPLE_MUSIC -> R.string.lyrics_animation_apple_music
        LyricsAnimationStyle.BRACCATO -> R.string.lyrics_animation_braccato
    }

@StringRes
internal fun lyricsAnimationDetail(style: LyricsAnimationStyle): Int =
    when (style) {
        LyricsAnimationStyle.CADENCE -> R.string.lyrics_animation_cadence_detail
        LyricsAnimationStyle.FERMATA -> R.string.lyrics_animation_fermata_detail
        LyricsAnimationStyle.VIBRATO -> R.string.lyrics_animation_vibrato_detail
        LyricsAnimationStyle.MARCATO -> R.string.lyrics_animation_marcato_detail
        LyricsAnimationStyle.LEGATO -> R.string.lyrics_animation_legato_detail
        LyricsAnimationStyle.PIZZICATO -> R.string.lyrics_animation_pizzicato_detail
        LyricsAnimationStyle.CLASSIC -> R.string.lyrics_animation_classic_detail
        LyricsAnimationStyle.CALM -> R.string.lyrics_animation_calm_detail
        LyricsAnimationStyle.APPLE_MUSIC -> R.string.lyrics_animation_apple_music_detail
        LyricsAnimationStyle.BRACCATO -> R.string.lyrics_animation_braccato_detail
    }

@StringRes
internal fun lyricsColourLabel(colour: LyricsColour): Int =
    when (colour) {
        LyricsColour.ARTWORK -> R.string.lyrics_colour_artwork
        LyricsColour.CONTROLS -> R.string.lyrics_colour_controls
        LyricsColour.NEUTRAL -> R.string.lyrics_colour_neutral
    }

@StringRes
internal fun lyricsColourDetail(colour: LyricsColour): Int =
    when (colour) {
        LyricsColour.ARTWORK -> R.string.lyrics_colour_artwork_detail
        LyricsColour.CONTROLS -> R.string.lyrics_colour_controls_detail
        LyricsColour.NEUTRAL -> R.string.lyrics_colour_neutral_detail
    }

@StringRes
internal fun lyricsGlowLabel(glow: LyricsGlow): Int =
    when (glow) {
        LyricsGlow.OFF -> R.string.lyrics_glow_off
        LyricsGlow.SOFT -> R.string.lyrics_glow_soft
        LyricsGlow.NORMAL -> R.string.lyrics_glow_normal
        LyricsGlow.BRIGHT -> R.string.lyrics_glow_bright
    }

@StringRes
internal fun lyricsBackgroundLabel(style: LyricsBackgroundStyle): Int =
    when (style) {
        LyricsBackgroundStyle.SOLID -> R.string.lyrics_background_solid
        LyricsBackgroundStyle.COLORFUL -> R.string.lyrics_background_colorful
        LyricsBackgroundStyle.MOVING -> R.string.lyrics_background_moving
    }

@StringRes
internal fun lyricsBackgroundDetail(style: LyricsBackgroundStyle): Int =
    when (style) {
        LyricsBackgroundStyle.SOLID -> R.string.lyrics_background_solid_detail
        LyricsBackgroundStyle.COLORFUL -> R.string.lyrics_background_colorful_detail
        LyricsBackgroundStyle.MOVING -> R.string.lyrics_background_moving_detail
    }

/** The stored lyric alignments, in the order the settings offer them. */
internal val LyricsAlignments = listOf(LYRICS_ALIGN_LEFT, LYRICS_ALIGN_CENTER, LYRICS_ALIGN_RIGHT)

@StringRes
internal fun lyricsAlignmentLabel(align: String): Int =
    when (align) {
        LYRICS_ALIGN_LEFT -> R.string.lyrics_align_short_left
        LYRICS_ALIGN_RIGHT -> R.string.lyrics_align_short_right
        else -> R.string.lyrics_align_short_center
    }
