package io.github.aedev.flow.player

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import io.github.aedev.flow.player.state.AudioTrackOption
import java.util.Locale

/**
 * The audio tracks of a file on the device (an MKV or MP4 with a dub or a commentary), from the
 * player's own [Tracks], chosen with a [TrackSelectionOverride]. Online videos pick between streams
 * instead, so this only applies while a local file plays.
 */
internal object LocalAudioTracks {
    fun groups(tracks: Tracks): List<Tracks.Group> = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }

    /** The picker's rows; empty for a file with one track, which has nothing to choose. */
    fun options(groups: List<Tracks.Group>): List<AudioTrackOption> {
        if (groups.size < 2) return emptyList()
        return groups.mapIndexed { index, group ->
            val format = group.getTrackFormat(0)
            AudioTrackOption(
                index = index,
                label = format.label.orEmpty(),
                language =
                    format.language
                        ?.takeUnless { it == C.LANGUAGE_UNDETERMINED }
                        ?.let { Locale.forLanguageTag(it).displayLanguage }
                        .orEmpty(),
                bitrate = format.bitrate.toLong().coerceAtLeast(0L),
            )
        }
    }

    fun selectedIndex(groups: List<Tracks.Group>): Int = groups.indexOfFirst { it.isSelected }.coerceAtLeast(0)

    /** [parameters] playing the [index]th audio group, or null when there is no such group. */
    fun select(
        parameters: TrackSelectionParameters,
        groups: List<Tracks.Group>,
        index: Int,
    ): TrackSelectionParameters? {
        val group = groups.getOrNull(index) ?: return null
        return parameters.buildUpon().setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
    }
}
