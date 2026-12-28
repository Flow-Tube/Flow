package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.MusicResponsiveListItemRenderer
import io.github.aedev.flow.innertube.models.Run
import io.github.aedev.flow.innertube.models.splitBySeparator
import io.github.aedev.flow.innertube.utils.parseTime

/**
 * How often a song was played or a video watched, in YouTube's own words ("3.7B plays"). Found by its
 * place, not its words, which come in the user's language: the last part after the first that links
 * nowhere and holds a number that is not a length.
 */
internal fun List<List<Run>>.countText(): String? =
    drop(1)
        .mapNotNull { part -> part.singleOrNull()?.takeIf { it.navigationEndpoint == null }?.text }
        .lastOrNull { text -> text.any(Char::isDigit) && text.parseTime() == null }

/** [countText] over every line under a row's title. An episode has a date there instead. */
internal fun MusicResponsiveListItemRenderer.countText(): String? {
    if (isEpisode) return null
    return flexColumns
        .drop(1)
        .flatMap {
            it.musicResponsiveListItemFlexColumnRenderer.text
                ?.runs
                ?.splitBySeparator()
                .orEmpty()
        }.countText()
}

/** The unlinked word before an album row's artist. A row that starts with its artist names no type. */
internal fun List<List<Run>>.releaseType(): String? =
    takeIf { it.size > 1 }
        ?.first()
        ?.singleOrNull()
        ?.takeIf { it.navigationEndpoint == null }
        ?.text
