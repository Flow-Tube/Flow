package io.github.aedev.flow.data.images

/**
 * The smaller i.ytimg files to try after a large one a video lacks. Many uploads have no hq720 or
 * maxresdefault, and every video has hqdefault.
 */
internal object YouTubeThumbnailFallback {
    private val largeThumbnail =
        Regex("""^https?://i\d*\.ytimg\.com/vi(?:_webp)?/([^/?#]+)/(maxresdefault|hq720|sddefault)\.(?:jpg|webp)(?:[?#].*)?$""")
    private val sizes = listOf("maxresdefault", "hq720", "sddefault", "hqdefault")

    /** [url] and then each smaller file, best first, or null when [url] is not a large YouTube thumbnail. */
    fun urls(url: String): List<String>? {
        val match = largeThumbnail.matchEntire(url) ?: return null
        val (id, name) = match.destructured
        return listOf(url) + sizes.drop(sizes.indexOf(name) + 1).map { "https://i.ytimg.com/vi/$id/$it.jpg" }
    }
}
