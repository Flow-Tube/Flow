package io.github.aedev.flow.ui.screens.recognition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recognition.RecognitionResult
import io.github.aedev.flow.ui.components.music.common.rememberMusicArtworkColors
import io.github.aedev.flow.ui.components.music.sheet.SaveSongSheet
import io.github.aedev.flow.ui.components.shared.FlowPopIn
import io.github.aedev.flow.ui.components.shared.FlowSpinner
import io.github.aedev.flow.ui.components.shared.flowArtistShape
import io.github.aedev.flow.ui.components.shared.flowHeroArtworkSize
import io.github.aedev.flow.utils.shareLink
import io.github.aedev.flow.utils.youtubeMusicWatchUrl

private const val SUBTITLE_ALPHA = 0.8f
private const val YEAR_LENGTH = 4
private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * The recognised song in the colours of its cover, which lands in the cookie the listening shapes
 * formed. Play and Radio need the [track] that was looked up: they wait, disabled, while
 * [lookingUp], and without a track found Search in Flow leads.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RecognitionResultCard(
    result: RecognitionResult,
    track: MusicTrack?,
    lookingUp: Boolean,
    onPlay: (MusicTrack) -> Unit,
    onRadio: (MusicTrack) -> Unit,
    onSearch: (String) -> Unit,
) {
    val coverUrl = result.coverArtHqUrl ?: result.coverArtUrl
    val colors = rememberMusicArtworkColors(coverUrl)
    val searchQuery = RecognitionViewModel.searchQueryFor(result.title, result.artist)

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.container, contentColor = colors.onContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowPopIn(index = 0) {
                Surface(
                    shape = flowArtistShape(),
                    color = colors.tonalContainer,
                    modifier = Modifier.size(flowHeroArtworkSize()),
                ) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = result.title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = colors.onContainer,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = result.artist,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onContainer.copy(alpha = SUBTITLE_ALPHA),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            albumAndYear(result)?.let { details ->
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onContainer.copy(alpha = SUBTITLE_ALPHA),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            result.genre?.takeIf { it.isNotBlank() }?.let { genre ->
                SuggestionChip(
                    onClick = { onSearch(genre) },
                    label = { Text(genre) },
                    colors = SuggestionChipDefaults.suggestionChipColors(labelColor = colors.onContainer),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val primaryColors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.onContainer,
                            contentColor = colors.container,
                            disabledContainerColor = colors.onContainer.copy(alpha = DISABLED_CONTAINER_ALPHA),
                            disabledContentColor = colors.onContainer.copy(alpha = DISABLED_CONTENT_ALPHA),
                        )
                    if (track != null || lookingUp) {
                        ResultButton(
                            icon = Icons.Rounded.PlayArrow,
                            label = stringResource(R.string.play),
                            onClick = { track?.let(onPlay) },
                            enabled = track != null,
                            loading = track == null,
                            colors = primaryColors,
                            shapes =
                                ButtonDefaults.shapes(
                                    shape = ButtonGroupDefaults.connectedLeadingButtonShape,
                                    pressedShape = ButtonGroupDefaults.connectedLeadingButtonPressShape,
                                ),
                        )
                        ResultButton(
                            icon = Icons.Rounded.Radio,
                            label = stringResource(R.string.radio),
                            onClick = { track?.let(onRadio) },
                            enabled = track != null,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = colors.tonalContainer,
                                    contentColor = colors.onContainer,
                                    disabledContainerColor = colors.onContainer.copy(alpha = DISABLED_CONTAINER_ALPHA),
                                    disabledContentColor = colors.onContainer.copy(alpha = DISABLED_CONTENT_ALPHA),
                                ),
                            shapes =
                                ButtonDefaults.shapes(
                                    shape = ButtonGroupDefaults.connectedTrailingButtonShape,
                                    pressedShape = ButtonGroupDefaults.connectedTrailingButtonPressShape,
                                ),
                        )
                    } else {
                        ResultButton(
                            icon = Icons.Rounded.Search,
                            label = stringResource(R.string.search_in_flow),
                            onClick = { onSearch(searchQuery) },
                            colors = primaryColors,
                            shapes = ButtonDefaults.shapes(),
                        )
                    }
                }
                ResultOverflowMenu(
                    result = result,
                    track = track,
                    onSearch = { onSearch(searchQuery) },
                    containerColor = colors.tonalContainer,
                    contentColor = colors.onContainer,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.ResultButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    colors: ButtonColors,
    shapes: ButtonShapes,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val height = ButtonDefaults.MinHeight
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = shapes,
        colors = colors,
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
        modifier =
            Modifier
                .weight(1f)
                .heightIn(min = height),
    ) {
        if (loading) {
            FlowSpinner(modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)), color = LocalContentColor.current)
        } else {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
        }
        Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(text = label, style = ButtonDefaults.textStyleFor(height), maxLines = 1)
    }
}

@Composable
private fun ResultOverflowMenu(
    result: RecognitionResult,
    track: MusicTrack?,
    onSearch: () -> Unit,
    containerColor: Color,
    contentColor: Color,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var expanded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val shareUrl = track?.let { youtubeMusicWatchUrl(it.videoId) } ?: result.shazamUrl

    Box {
        FilledTonalIconButton(
            onClick = { expanded = true },
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = containerColor, contentColor = contentColor),
        ) {
            Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (track != null) {
                MenuItem(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.add_to_playlist)) {
                    expanded = false
                    saving = true
                }
                MenuItem(Icons.Rounded.Search, stringResource(R.string.search_in_flow)) {
                    expanded = false
                    onSearch()
                }
            }
            result.shazamUrl?.takeIf { it.isNotBlank() }?.let { url ->
                MenuItem(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.recognition_open_in_shazam)) {
                    expanded = false
                    uriHandler.openUri(url)
                }
            }
            shareUrl?.takeIf { it.isNotBlank() }?.let { url ->
                MenuItem(Icons.Rounded.Share, stringResource(R.string.share)) {
                    expanded = false
                    shareLink(context, url, result.title)
                }
            }
        }
    }
    if (saving && track != null) {
        SaveSongSheet(track = track, onDismiss = { saving = false })
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) },
        onClick = onClick,
    )
}

@Composable
private fun albumAndYear(result: RecognitionResult): String? {
    val year = result.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.length == YEAR_LENGTH && it.all(Char::isDigit) }
    val parts = listOfNotNull(result.album?.takeIf { it.isNotBlank() }, year)
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ${stringResource(R.string.metadata_separator)} ")
}
