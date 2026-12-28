package io.github.aedev.flow.innertube.pages.search

import io.github.aedev.flow.innertube.YouTube.SearchFilter
import io.github.aedev.flow.innertube.YouTubeSearchParams
import io.github.aedev.flow.innertube.models.SectionListRenderer
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/** What a music search says about the query it ran, from the item section that leads its results. */
internal fun List<SectionListRenderer.Content>.searchCorrection(): SearchCorrection? =
    firstNotNullOfOrNull { section ->
        section.itemSectionRenderer?.contents?.firstNotNullOfOrNull {
            searchCorrection(it.showingResultsForRenderer, it.didYouMeanRenderer)
        }
    }

/** The params that search the text as typed, within [filter] when one is picked. */
internal fun exactMusicSearchParams(filter: SearchFilter? = null): String? {
    val exact = YouTubeSearchParams.build(exactQuery = true) ?: return filter?.value
    if (filter == null) return exact
    // Fields of a serialized protobuf message can be appended, so the filter itself is left as it is.
    return Base64.getEncoder().encodeToString(decoded(filter.value) + decoded(exact)).urlEncoded()
}

private fun decoded(params: String): ByteArray = Base64.getDecoder().decode(URLDecoder.decode(params, UTF_8))

private fun String.urlEncoded(): String = URLEncoder.encode(this, UTF_8)

private val UTF_8 = Charsets.UTF_8.name()
