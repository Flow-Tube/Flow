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
import io.github.aedev.flow.ui.components.music.header.MusicSectionHeader
import io.github.aedev.flow.ui.theme.Dimensions
import io.github.aedev.flow.utils.formatViewCount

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
    extraFigures: List<ArtistFigure> = emptyList(),
) {
    val figures = artistFigures(artist) + extraFigures
    if (artist.description.isEmpty() && figures.isEmpty()) return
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

/** The digits of the About shelf's view line, whatever the locale groups them with. */
internal fun totalViews(text: String): Long? = text.filter(Char::isDigit).toLongOrNull()?.takeIf { it > 0 }
