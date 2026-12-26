package io.github.aedev.flow.data.music.artwork

/** The tallest music video stream fetched as motion artwork. */
enum class MusicVideoArtworkQuality(
    val maxHeight: Int,
) {
    P360(360),
    P480(480),
    P720(720),
}

/** Whether a music video loops as a few short clips or plays whole. */
enum class MusicVideoArtworkLength {
    SHORT_CLIPS,
    FULL_VIDEO,
}

/** How a music video plays as motion artwork; the defaults are what it always did. */
data class MusicVideoArtworkOptions(
    val quality: MusicVideoArtworkQuality = MusicVideoArtworkQuality.P480,
    val length: MusicVideoArtworkLength = MusicVideoArtworkLength.SHORT_CLIPS,
)

internal fun resolveMusicVideoArtworkQuality(stored: String?): MusicVideoArtworkQuality =
    MusicVideoArtworkQuality.entries.firstOrNull { it.name == stored } ?: MusicVideoArtworkQuality.P480

internal fun resolveMusicVideoArtworkLength(stored: String?): MusicVideoArtworkLength =
    MusicVideoArtworkLength.entries.firstOrNull { it.name == stored } ?: MusicVideoArtworkLength.SHORT_CLIPS
