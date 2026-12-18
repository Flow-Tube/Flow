package io.github.aedev.flow.player.musicvideo

/** The tallest picture the song and video switch plays; Auto keeps to [MusicVideoFormats.maxHeight]. */
enum class MusicVideoQuality(
    val height: Int?,
) {
    AUTO(null),
    P360(360),
    P480(480),
    P720(720),
    P1080(1080),
    ;

    fun maxHeight(onWifi: Boolean): Int = height ?: MusicVideoFormats.maxHeight(onWifi)
}

internal fun resolveMusicVideoQuality(stored: String?): MusicVideoQuality =
    MusicVideoQuality.entries.firstOrNull { it.name == stored } ?: MusicVideoQuality.AUTO
