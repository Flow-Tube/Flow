package io.github.aedev.flow.player.audio

import kotlin.math.pow

private const val SEMITONES_PER_OCTAVE = 12.0

/** The pitch multiplier Media3 takes for a shift of [semitones]. */
internal fun pitchFactor(semitones: Float): Float = 2.0.pow(semitones / SEMITONES_PER_OCTAVE).toFloat()
