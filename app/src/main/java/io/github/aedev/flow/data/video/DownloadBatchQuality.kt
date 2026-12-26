package io.github.aedev.flow.data.video

/**
 * The quality a batch of downloads uses: new uploads from chosen channels, or a playlist. [SAME_AS_DOWNLOADS]
 * follows the default download quality. Stored by name, so the constants must not be renamed.
 */
enum class DownloadBatchQuality(
    val audioOnly: Boolean,
    val targetHeight: Int?,
) {
    SAME_AS_DOWNLOADS(false, null),
    BEST(false, 0),
    Q_2160P(false, 2160),
    Q_1440P(false, 1440),
    Q_1080P(false, 1080),
    Q_720P(false, 720),
    Q_480P(false, 480),
    AUDIO_ONLY(true, null),
    ;

    companion object {
        fun fromStorage(value: String?): DownloadBatchQuality = entries.firstOrNull { it.name == value } ?: SAME_AS_DOWNLOADS
    }
}
