package io.github.aedev.flow.data.local

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The software a [VideoInstance] runs, which decides the API Flow speaks to it. Stored by [key]. */
enum class VideoInstanceKind(
    val key: String,
) {
    INVIDIOUS("invidious"),
    PIPED("piped"),
    ;

    companion object {
        fun fromKey(key: String?): VideoInstanceKind = entries.find { it.key == key } ?: INVIDIOUS
    }
}

/** When Flow asks a [VideoInstance]. Stored by [key]. */
enum class VideoInstanceUse(
    val key: String,
) {
    WHEN_YOUTUBE_FAILS("fallback"),
    FIRST("first"),
    ;

    companion object {
        fun fromKey(key: String?): VideoInstanceUse = entries.find { it.key == key } ?: WHEN_YOUTUBE_FAILS
    }
}

/** An Invidious or Piped server the user picked to play videos through (#2739). [url] is as [normalizeUrl] returns it. */
data class VideoInstance(
    val url: String,
    val kind: VideoInstanceKind,
    val use: VideoInstanceUse = VideoInstanceUse.WHEN_YOUTUBE_FAILS,
) {
    companion object {
        private val PagePaths = setOf("watch", "feed", "api", "search", "channel", "trending", "preferences")

        /** [text] as a base address without a trailing slash, HTTPS unless it says otherwise; null when it is not one. */
        fun normalizeUrl(text: String): String? {
            val typed = text.trim()
            if (typed.isEmpty() || typed.any(Char::isWhitespace)) return null
            val parsed = (if ("://" in typed) typed else "https://$typed").toHttpUrlOrNull() ?: return null
            val isPage = parsed.pathSegments.first().lowercase() in PagePaths
            return parsed
                .newBuilder()
                .username("")
                .password("")
                .query(null)
                .fragment(null)
                .apply { if (isPage) encodedPath("/") }
                .build()
                .toString()
                .trimEnd('/')
        }
    }
}
