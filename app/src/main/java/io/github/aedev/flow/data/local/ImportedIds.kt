package io.github.aedev.flow.data.local

/** The video id in a youtube.com/watch or youtu.be link. */
internal fun extractYouTubeVideoId(url: String): String? =
    when {
        url.contains("youtube.com/watch") -> {
            val queryStart = url.indexOf('?')
            if (queryStart == -1) {
                null
            } else {
                url
                    .substring(queryStart + 1)
                    .split('&')
                    .firstOrNull { it.startsWith("v=") }
                    ?.substring(2)
                    ?.takeIf { it.isNotBlank() }
            }
        }

        url.contains("youtu.be/") -> {
            url
                .substringAfter("youtu.be/")
                .substringBefore("?")
                .substringBefore("/")
                .takeIf { it.isNotBlank() }
        }

        else -> {
            null
        }
    }

private val BareChannelId = Regex("UC[A-Za-z0-9_-]{22}")

/** The channel id or name in a channel link; LibreTube stores the id on its own. */
internal fun extractImportedChannelId(url: String?): String {
    val normalized = url.orEmpty()
    if (BareChannelId.matches(normalized)) return normalized
    return when {
        normalized.contains("/channel/") -> normalized.substringAfter("/channel/")
        normalized.contains("/@") -> normalized.substringAfter("/@")
        normalized.contains("/user/") -> normalized.substringAfter("/user/")
        else -> ""
    }.substringBefore("/").substringBefore("?")
}
