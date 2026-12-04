/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.similarity.ArtistFacts
import io.github.aedev.flow.ui.components.music.header.MusicSectionHeader
import io.github.aedev.flow.ui.theme.Dimensions
import io.github.aedev.flow.utils.formatViewCount
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val MAX_GENRES = 5
private const val MAX_LINKS = 4
private const val PERSON_TYPE = "Person"
private const val YEAR_LENGTH = 4
private val SHOWN_LINK_KINDS = setOf("official homepage", "social network", "bandcamp", "soundcloud")

/** One figure in the About grid: a large [value] over its [label]. */
internal data class ArtistFigure(
    val value: String,
    val label: String,
)

/**
 * The end of the artist page: the plain-text bio, then the artist's figures two to a row on one
 * container. Shown when there is a bio or at least one figure.
 */
@Composable
internal fun ArtistAbout(
    artist: ArtistDetails,
    bioExpanded: Boolean,
    onToggleBio: () -> Unit,
    modifier: Modifier = Modifier,
    facts: ArtistFacts? = null,
    onGenreClick: ((String) -> Unit)? = null,
) {
    val figures = artistFigures(artist) + factFigures(facts)
    val genres = facts?.genres.orEmpty().take(MAX_GENRES)
    val links =
        facts
            ?.links
            .orEmpty()
            .filter { it.kind in SHOWN_LINK_KINDS }
            .take(MAX_LINKS)
    if (artist.description.isEmpty() && figures.isEmpty() && genres.isEmpty() && links.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.about))
        if (artist.description.isNotEmpty()) {
            ArtistBio(
                description = artist.description,
                links = artist.descriptionLinks,
                isExpanded = bioExpanded,
                onToggleExpanded = onToggleBio,
            )
        }
        if (figures.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.large,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimensions.ContentPaddingHorizontal),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    figures.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { figure -> FigureCell(figure, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (genres.isNotEmpty()) ArtistGenres(genres, onGenreClick)
        if (links.isNotEmpty()) ArtistLinks(links)
    }
}

@Composable
private fun FigureCell(
    figure: ArtistFigure,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(text = figure.value, style = MaterialTheme.typography.titleLargeEmphasized)
        Text(
            text = figure.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun artistFigures(artist: ArtistDetails): List<ArtistFigure> =
    listOfNotNull(
        artist.subscriberCount
            .takeIf { it > 0 }
            ?.let { ArtistFigure(formatViewCount(it), stringResource(R.string.subscribers)) },
        artist.totalViewsText
            ?.let(::totalViews)
            ?.let { ArtistFigure(formatViewCount(it), stringResource(R.string.artist_total_views)) },
    )

@Composable
private fun factFigures(facts: ArtistFacts?): List<ArtistFigure> {
    if (facts == null) return emptyList()
    val place = facts.beginArea ?: facts.area
    val date = facts.beginDate?.let(::readableDate)
    val isPerson = facts.type == PERSON_TYPE
    val origin =
        place?.let {
            val label =
                when {
                    date == null -> stringResource(R.string.artist_origin)
                    isPerson -> stringResource(R.string.artist_born_template, date)
                    else -> stringResource(R.string.artist_formed_template, date)
                }
            ArtistFigure(it, label)
        }
    return listOfNotNull(
        origin,
        facts.listeners?.takeIf { it > 0 }?.let { ArtistFigure(formatViewCount(it), stringResource(R.string.artist_lastfm_listeners)) },
        facts.playCount?.takeIf { it > 0 }?.let { ArtistFigure(formatViewCount(it), stringResource(R.string.artist_lastfm_scrobbles)) },
    )
}

/** "2003-07-01" as a medium localized date, "2003" as itself. */
internal fun readableDate(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }
        .getOrDefault(isoDate.take(YEAR_LENGTH))

/** The digits of the About shelf's view line, whatever the locale groups them with. */
internal fun totalViews(text: String): Long? = text.filter(Char::isDigit).toLongOrNull()?.takeIf { it > 0 }
