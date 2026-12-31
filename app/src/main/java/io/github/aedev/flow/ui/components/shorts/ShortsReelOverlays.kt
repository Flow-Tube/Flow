package io.github.aedev.flow.ui.components.shorts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.ThumbnailQuality
import io.github.aedev.flow.innertube.pages.reel.reelPosterUrl
import io.github.aedev.flow.ui.components.shared.LocalThumbnailQuality
import io.github.aedev.flow.ui.components.shared.VideoThumbnailImage
import io.github.aedev.flow.ui.theme.PlayerScrim
import io.github.aedev.flow.ui.theme.PlayerScrimContent
import io.github.aedev.flow.ui.theme.PlayerScrimImmersiveBackdrop
import io.github.aedev.flow.ui.theme.PlayerScrimPanel
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.delay

private const val LIKE_BURST_MS = 800L
private const val PAUSE_INDICATOR_SCALE_IN = 0.6f
private const val PAUSE_INDICATOR_SCALE_OUT = 1.2f
private const val LIKE_BURST_SCALE_IN = 0.3f
private const val LIKE_BURST_SCALE_OUT = 1.4f
private const val ICON_SWAP_SCALE = 0.7f

internal object ShortsOverlayDefaults {
    /** Text resting on video keeps a soft shadow so a bright frame cannot swallow it. */
    val TextShadow = Shadow(color = PlayerScrim, blurRadius = 4f)
    val ControlsBottomOffset = 34.dp
    val SeekBarTouchHeight = 28.dp
    val SpeedBoostTopPadding = 80.dp
    val AutoScrollBadgeTopPadding = 56.dp
    val PauseIndicatorSize = 72.dp
    val PauseIndicatorIconSize = 40.dp
    val LikeBurstSize = 120.dp
    val FailedNoticeMaxWidth = 240.dp

    /** Room left between captions and the title and channel rows under them. */
    val CaptionsGap = 8.dp
}

/** The reel's poster, shown until its first frame and never while it is buffering mid-play. */
@Composable
internal fun ShortsReelPoster(
    visible: Boolean,
    videoId: String,
    thumbnailUrl: String,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        // The player owns this frame: with thumbnails off it still loads the smallest portrait tier.
        val quality = LocalThumbnailQuality.current
        CompositionLocalProvider(
            LocalThumbnailQuality provides (if (quality == ThumbnailQuality.OFF) ThumbnailQuality.LOW else quality),
        ) {
            VideoThumbnailImage(
                videoId = videoId,
                model = thumbnailUrl.takeIf(ThumbnailUrlResolver::isPortraitReelPoster) ?: reelPosterUrl(videoId),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                portrait = true,
            )
        }
    }
}

@Composable
internal fun ShortsAutoScrollBadge(
    visible: Boolean,
    seconds: Int,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        Surface(color = PlayerScrimPanel, shape = CircleShape) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = PlayerScrimContent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.shorts_auto_scroll_active_template, seconds),
                    color = PlayerScrimContent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun ShortsPauseIndicator(
    visible: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter =
            scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = PAUSE_INDICATOR_SCALE_IN) +
                fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit =
            scaleOut(MaterialTheme.motionScheme.defaultEffectsSpec(), targetScale = PAUSE_INDICATOR_SCALE_OUT) +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        Box(
            modifier =
                Modifier
                    .size(ShortsOverlayDefaults.PauseIndicatorSize)
                    .background(PlayerScrimImmersiveBackdrop, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val iconSwapSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(iconSwapSpec, initialScale = ICON_SWAP_SCALE) + fadeIn(iconSwapSpec)) togetherWith
                        (scaleOut(iconSwapSpec, targetScale = ICON_SWAP_SCALE) + fadeOut(iconSwapSpec))
                },
                label = "shorts_play_pause",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = stringResource(if (playing) R.string.cd_play else R.string.cd_pause),
                    tint = PlayerScrimContent,
                    modifier = Modifier.size(ShortsOverlayDefaults.PauseIndicatorIconSize),
                )
            }
        }
    }
}

/** Plays a Short that stopped at its end again; it stays until tapped, in the pause symbol's place. */
@Composable
internal fun ShortsReplayButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter =
            scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = PAUSE_INDICATOR_SCALE_IN) +
                fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        modifier = modifier,
    ) {
        ShortsCentreButton(icon = Icons.Rounded.Replay, label = stringResource(R.string.player_replay), onClick = onClick)
    }
}

/** Says that the reel cannot go on by itself, over its last picture, and loads it again on a tap. */
@Composable
internal fun ShortsReelFailedNotice(
    visible: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShortsCentreButton(icon = Icons.Rounded.Refresh, label = stringResource(R.string.action_retry), onClick = onRetry)
            Surface(color = PlayerScrimPanel, shape = MaterialTheme.shapes.medium) {
                Text(
                    text = stringResource(R.string.shorts_playback_failed),
                    color = PlayerScrimContent,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .widthIn(max = ShortsOverlayDefaults.FailedNoticeMaxWidth)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun ShortsCentreButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = PlayerScrimImmersiveBackdrop,
                contentColor = PlayerScrimContent,
            ),
        modifier = Modifier.size(ShortsOverlayDefaults.PauseIndicatorSize),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(ShortsOverlayDefaults.PauseIndicatorIconSize),
        )
    }
}

/** The heart that bursts out of a double tap and clears itself. */
@Composable
internal fun ShortsLikeBurst(
    visible: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter =
            scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = LIKE_BURST_SCALE_IN) +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit =
            scaleOut(MaterialTheme.motionScheme.defaultEffectsSpec(), targetScale = LIKE_BURST_SCALE_OUT) +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        Icon(
            imageVector = Icons.Filled.ThumbUp,
            contentDescription = stringResource(R.string.cd_liked),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(ShortsOverlayDefaults.LikeBurstSize),
        )
        LaunchedEffect(Unit) {
            delay(LIKE_BURST_MS)
            onFinished()
        }
    }
}
