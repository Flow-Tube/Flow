package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.artwork.ArtworkChoice
import io.github.aedev.flow.data.music.artwork.ArtworkSource
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSelectionRow
import io.github.aedev.flow.ui.components.shared.artworkSourceDescription
import io.github.aedev.flow.ui.components.shared.artworkSourceLabel
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsPageHeader
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsSheet
import io.github.aedev.flow.ui.screens.music.AnimatedArtworkViewModel

/** Automatic, each source, then the still cover. */
private val ArtworkChoiceRows: List<ArtworkChoice?> =
    listOf(null) + ArtworkSource.entries.map(::ArtworkChoice) + ArtworkChoice(source = null)

/** What [choice] is called; null is automatic. */
@Composable
internal fun artworkChoiceLabel(choice: ArtworkChoice?): String =
    when {
        choice == null -> stringResource(R.string.animated_artwork_automatic)
        else -> choice.source?.let { stringResource(artworkSourceLabel(it)) } ?: stringResource(R.string.animated_artwork_still)
    }

@Composable
private fun artworkChoiceDescription(choice: ArtworkChoice?): String =
    when {
        choice == null -> stringResource(R.string.animated_artwork_automatic_desc)
        else -> choice.source?.let { stringResource(artworkSourceDescription(it)) } ?: stringResource(R.string.animated_artwork_still_desc)
    }

/** Where [track]'s animated artwork comes from, for this song only. It stays open, so the result shows behind it. */
@Composable
internal fun AnimatedArtworkSheet(
    track: MusicTrack,
    viewModel: AnimatedArtworkViewModel,
    onDismiss: () -> Unit,
) {
    val choice by remember(track.videoId) { viewModel.choiceFor(track.videoId) }.collectAsStateWithLifecycle(null)
    val nothingFoundFor by viewModel.nothingFoundFor.collectAsStateWithLifecycle()

    QuickActionsSheet(onDismiss = onDismiss) { sheet ->
        QuickActionsPageHeader(
            title = stringResource(R.string.player_appearance_animated_artwork_title),
            onBack = null,
            onClose = sheet::close,
        )
        FlowRowGroup {
            ArtworkChoiceRows.forEachIndexed { index, row ->
                val selected = row == choice
                val asksASource = row == null || row.source != null
                FlowSelectionRow(
                    title = artworkChoiceLabel(row),
                    supportingText =
                        if (selected && asksASource && nothingFoundFor == track.videoId) {
                            stringResource(R.string.animated_artwork_nothing_found)
                        } else {
                            artworkChoiceDescription(row)
                        },
                    selected = selected,
                    onClick = { viewModel.choose(track, row) },
                    shape = flowRowGroupShape(index = index, count = ArtworkChoiceRows.size),
                )
            }
        }
    }
}
