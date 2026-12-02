package io.github.aedev.flow.data.local

/**
 * The client the video ladder asks first (#2235), stored by [key]. [AUTOMATIC] keeps the built-in
 * order; any other choice is tried before it, and the built-in order follows when it fails.
 */
enum class StreamClient(
    val key: String,
) {
    AUTOMATIC("automatic"),
    VISIONOS("visionos"),
    VISIONOS_EXPERIMENTAL("visionos_experimental"),
    MOBILE_WEB("mweb"),
    WEB("web"),
    TV("tv"),
    TV_SIMPLY("tv_simply"),
    ANDROID_VR("android_vr"),
    ;

    companion object {
        fun fromKey(key: String?): StreamClient = entries.find { it.key == key } ?: AUTOMATIC
    }
}
