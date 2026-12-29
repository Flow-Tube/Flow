package io.github.aedev.flow.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocalAudioTracksTest {
    private fun audio(
        id: String,
        language: String?,
        selected: Boolean,
        label: String? = null,
        support: Int = C.FORMAT_HANDLED,
    ): Tracks.Group {
        val format =
            Format
                .Builder()
                .setId(id)
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setLanguage(language)
                .setLabel(label)
                .build()
        return Tracks.Group(TrackGroup(id, format), false, intArrayOf(support), booleanArrayOf(selected))
    }

    private val video =
        Tracks.Group(
            TrackGroup("v", Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(true),
        )

    @Test
    fun `a two track file lists both audio tracks and marks the playing one`() {
        val groups = LocalAudioTracks.groups(Tracks(listOf(video, audio("a", "en", false), audio("b", "de", true, "Commentary"))))

        val options = LocalAudioTracks.options(groups)

        assertThat(options.map { it.label }).containsExactly("", "Commentary").inOrder()
        assertThat(options.map { it.language }).isNotEmpty()
        assertThat(LocalAudioTracks.selectedIndex(groups)).isEqualTo(1)
    }

    @Test
    fun `a file with one audio track lists that track`() {
        val groups = LocalAudioTracks.groups(Tracks(listOf(video, audio("a", "en", true))))

        assertThat(LocalAudioTracks.options(groups).map { it.isSupported }).containsExactly(true)
    }

    @Test
    fun `a track the device cannot decode is listed but cannot be chosen`() {
        val unsupported = audio("a", "ja", false, support = C.FORMAT_UNSUPPORTED_SUBTYPE)
        val groups = LocalAudioTracks.groups(Tracks(listOf(video, unsupported, audio("b", "en", false))))

        assertThat(LocalAudioTracks.options(groups).map { it.isSupported }).containsExactly(false, true).inOrder()
        assertThat(LocalAudioTracks.selectedIndex(groups)).isEqualTo(1)
        assertThat(LocalAudioTracks.select(TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT, groups, 0)).isNull()
    }

    @Test
    fun `choosing a track overrides audio to that group`() {
        val groups = LocalAudioTracks.groups(Tracks(listOf(audio("a", "en", true), audio("b", "de", false))))

        val chosen = LocalAudioTracks.select(TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT, groups, 1)!!

        assertThat(chosen.overrides.keys).containsExactly(groups[1].mediaTrackGroup)
        assertThat(LocalAudioTracks.select(TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT, groups, 5)).isNull()
    }
}
