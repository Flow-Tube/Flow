package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.artwork.AnimatedArtworkLookup
import io.github.aedev.flow.data.music.artwork.ArtworkChoice
import io.github.aedev.flow.data.music.artwork.ArtworkResult
import io.github.aedev.flow.data.music.artwork.ArtworkSource
import io.github.aedev.flow.data.music.artwork.ArtworkWords
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.shared.ArtworkThumbnail
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSpinner
import io.github.aedev.flow.ui.components.shared.artworkSourceLabel
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionRow
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsGroup
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsPageHeader
import io.github.aedev.flow.ui.screens.music.ArtworkPickProblem
import io.github.aedev.flow.ui.screens.music.ArtworkSearchState
import io.github.aedev.flow.ui.screens.music.ArtworkSearchViewModel

private val ResultArtworkSize = 48.dp
private val RowSpinnerSize = 24.dp
private val PageTextPadding = 24.dp

/** Finds [track]'s animated artwork by other words. A result is handed to [onPicked] only once it is known to have artwork. */
@Composable
internal fun ArtworkSearchPage(
    track: MusicTrack,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onPicked: (ArtworkChoice) -> Unit,
    viewModel: ArtworkSearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(track.videoId) { viewModel.open(track) }

    QuickActionsPageHeader(title = stringResource(R.string.animated_artwork_search), onBack = onBack, onClose = onClose)
    ArtworkSearchFields(track = track, onSearch = { viewModel.search(track, it) })
    ArtworkSource.entries.forEach { source ->
        QuickActionsGroup(
            title = stringResource(artworkSourceLabel(source)),
            rows = state.results[source].orEmpty().map { artworkResultRow(it, state) { viewModel.pick(track, it, onPicked) } },
        )
    }
    ArtworkSearchStatus(state)
}

@Composable
private fun ArtworkSearchStatus(state: ArtworkSearchState) {
    if (state.searching.isNotEmpty()) {
        Column(modifier = Modifier.fillMaxWidth().padding(PageTextPadding), horizontalAlignment = Alignment.CenterHorizontally) {
            FlowSpinner()
        }
        return
    }
    val message =
        when {
            !state.searched -> return
            state.failed.isNotEmpty() -> stringResource(R.string.animated_artwork_search_failed)
            state.results.isEmpty() -> stringResource(R.string.animated_artwork_search_empty)
            else -> return
        }
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(PageTextPadding),
    )
}

private fun artworkResultRow(
    result: ArtworkResult,
    state: ArtworkSearchState,
    onClick: () -> Unit,
): QuickActionRow =
    QuickActionRow(key = "${result.choice.source}/${result.choice.pick?.id}") { shape ->
        val supporting =
            when (state.problems[result.choice]) {
                ArtworkPickProblem.NO_LOOP -> stringResource(R.string.animated_artwork_search_no_loop)
                ArtworkPickProblem.FAILED -> stringResource(R.string.animated_artwork_search_check_failed)
                null -> listOfNotNull(result.artist.ifBlank { null }, result.year).joinToString(" · ")
            }
        FlowNavRow(
            title = result.title,
            supportingText = supporting,
            onClick = onClick,
            enabled = state.checking == null,
            showChevron = false,
            shape = shape,
            leadingContent = {
                ArtworkThumbnail(thumbnailUrl = result.thumbnailUrl, size = ResultArtworkSize, placeholder = Icons.Outlined.MusicNote)
            },
            trailingContent =
                if (state.checking == result.choice) {
                    { FlowSpinner(modifier = Modifier.size(RowSpinnerSize)) }
                } else {
                    null
                },
        )
    }

/** The words to search with, filled in from the song. */
@Composable
private fun ArtworkSearchFields(
    track: MusicTrack,
    onSearch: (ArtworkWords) -> Unit,
) {
    var title by rememberSaveable(track.videoId) { mutableStateOf(track.title) }
    var artist by rememberSaveable(track.videoId) { mutableStateOf(track.artist) }
    var album by rememberSaveable(track.videoId) { mutableStateOf(AnimatedArtworkLookup.withKnownAlbum(track).album) }
    val focusManager = LocalFocusManager.current
    val search = {
        if (title.isNotBlank()) {
            focusManager.clearFocus()
            onSearch(ArtworkWords(title.trim(), artist.trim(), album.trim()))
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageTextPadding, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArtworkSearchField(title, { title = it }, stringResource(R.string.title_label), ImeAction.Next, search)
        ArtworkSearchField(artist, { artist = it }, stringResource(R.string.artist_label), ImeAction.Next, search)
        ArtworkSearchField(album, { album = it }, stringResource(R.string.album_label), ImeAction.Search, search)
        FilledTonalButton(onClick = search, enabled = title.isNotBlank(), modifier = Modifier.align(Alignment.End)) {
            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.search))
        }
    }
}

@Composable
private fun ArtworkSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    imeAction: ImeAction,
    onSearch: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier.fillMaxWidth(),
    )
}
