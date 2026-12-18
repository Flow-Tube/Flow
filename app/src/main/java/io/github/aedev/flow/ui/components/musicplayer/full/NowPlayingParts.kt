package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerMainActionButtons
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerPlainActions
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerRowState
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerSecondaryActions
import io.github.aedev.flow.ui.components.musicplayer.controls.classicRowButtons
import io.github.aedev.flow.ui.components.shared.LocalMarqueeEnabled

internal val PlayerHorizontalPadding = 28.dp

/** The cover with its elevation; under the immersive background the full-bleed art is the cover. */
@Composable
internal fun PlayerArtworkFrame(
    immersive: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            modifier
                .then(
                    if (immersive) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = if (isPlaying) 24.dp else 8.dp,
                            shape = RoundedCornerShape(8.dp),
                        )
                    },
                ).clip(RoundedCornerShape(8.dp)),
    ) {
        content()
    }
}

@Composable
internal fun PlayerTrackHeader(
    title: String,
    artist: String,
    onArtistClick: () -> Unit,
    animateTrackText: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    onLikeClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    showLike: Boolean = true,
    showDownload: Boolean = true,
    plainActions: Boolean = false,
    // The title in the controls' accent, which the header draws with.
    accentTitle: Boolean = false,
    // Takes the Like and Download place, as the lyrics on the cover do with their own buttons.
    trailing: (@Composable () -> Unit)? = null,
    // Before the title, as the cover's thumbnail is while lyrics hold its place.
    leading: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "title",
            ) { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (accentTitle) colorScheme.primary else colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.trackTextMarquee(animateTrackText),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            AnimatedContent(
                targetState = artist,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "artist",
            ) { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onArtistClick).trackTextMarquee(animateTrackText),
                )
            }
        }

        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        } else if (showLike || showDownload) {
            Spacer(modifier = Modifier.width(12.dp))
            PlayerMainActionButtons(
                isLiked = isLiked,
                isDownloaded = isDownloaded,
                onLikeClick = onLikeClick,
                onDownloadClick = onDownloadClick,
                onAddToPlaylist = onAddToPlaylist,
                showLike = showLike,
                showDownload = showDownload,
                plain = plainActions,
            )
        }
    }
}

/** Keeps looping so a long name can be read in full. The caller stops it whenever nobody can see it. */
@Composable
private fun Modifier.trackTextMarquee(enabled: Boolean): Modifier =
    if (enabled && LocalMarqueeEnabled.current) {
        basicMarquee(
            iterations = Int.MAX_VALUE,
            repeatDelayMillis = 10_000,
            initialDelayMillis = 3000,
            velocity = 30.dp,
        )
    } else {
        this
    }

@Composable
internal fun PlayerActionRow(
    buttons: List<PlayerRowButton>,
    state: PlayerRowState,
    onLyricsClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onRepeatClick: () -> Unit,
    onQueueClick: () -> Unit,
    sheets: FullPlayerSheetState,
    modifier: Modifier = Modifier,
    style: MusicButtonStyle = MusicButtonStyle.MODERN,
    onLikeClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onAnimatedArtworkClick: () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val onClick = { button: PlayerRowButton ->
        when (button) {
            PlayerRowButton.LIKE -> onLikeClick()
            PlayerRowButton.DOWNLOAD -> onDownloadClick()
            PlayerRowButton.LYRICS -> onLyricsClick()
            PlayerRowButton.SHUFFLE -> onShuffleClick()
            PlayerRowButton.REPEAT -> onRepeatClick()
            PlayerRowButton.QUEUE -> onQueueClick()
            PlayerRowButton.ANIMATED_ARTWORK -> onAnimatedArtworkClick()
            else -> sheets.open(button)
        }
    }
    if (style == MusicButtonStyle.CLASSIC) {
        PlayerPlainActions(classicRowButtons(buttons), state, onClick, onMoreClick = { sheets.moreOptions = true }, modifier)
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerSecondaryActions(buttons = buttons, state = state, onClick = onClick, modifier = Modifier.weight(1f))
        FilledTonalIconButton(
            onClick = { sheets.moreOptions = true },
            modifier = Modifier.size(42.dp),
            shape = CircleShape,
            colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                ),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.more_options),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
