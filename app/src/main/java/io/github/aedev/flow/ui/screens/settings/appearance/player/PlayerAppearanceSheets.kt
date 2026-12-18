package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.GestureOverlayStyle
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import io.github.aedev.flow.data.local.LyricsColour
import io.github.aedev.flow.data.local.MiniBarSwipeAction
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.QueueSwipeAction
import io.github.aedev.flow.data.local.SliderStyle
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsAnimationDetail
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsAnimationLabel
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsColourDetail
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsColourLabel
import io.github.aedev.flow.ui.components.musicplayer.queue.labelRes
import io.github.aedev.flow.ui.components.musicplayer.queue.rowSwipe
import io.github.aedev.flow.ui.components.settings.SettingsPreviewSheet
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog
import io.github.aedev.flow.ui.components.shared.labelRes

internal enum class PreviewSheet {
    SLIDER,
    BACKGROUND,
    IMMERSIVE_LOOK,
    GESTURE,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    QUEUE_SWIPE_LEFT,
    QUEUE_SWIPE_RIGHT,
    PLAYER_BUTTONS,
    LYRICS_ANIMATION,
    ARTWORK_SOURCES,
    LYRICS_COLOUR,
}

/** The Player appearance sheet [sheet] names, each reading its current choice from [viewModel]. */
@Composable
internal fun PlayerAppearanceSheets(
    sheet: PreviewSheet?,
    viewModel: PlayerAppearanceViewModel,
    onDismiss: () -> Unit,
) {
    when (sheet) {
        PreviewSheet.SLIDER -> {
            val sliderStyle by viewModel.sliderStyle.collectAsStateWithLifecycle()
            SettingsPreviewSheet(
                title = stringResource(R.string.player_appearance_style_title),
                subtitle = stringResource(R.string.player_appearance_style_subtitle),
                options = SliderStyle.entries,
                selected = sliderStyle,
                label = { stringResource(sliderStyleLabel(it)) },
                onSelect = viewModel::setSliderStyle,
                onDismiss = onDismiss,
                preview = { SliderStylePreview(it) },
            )
        }

        PreviewSheet.BACKGROUND -> {
            val musicBackground by viewModel.musicBackground.collectAsStateWithLifecycle()
            val followLightTheme by viewModel.followLightTheme.collectAsStateWithLifecycle()
            SettingsPreviewSheet(
                title = stringResource(R.string.player_background_style_title),
                options = MusicPlayerBackgroundStyle.entries,
                selected = musicBackground,
                label = { stringResource(musicBackgroundLabel(it)) },
                onSelect = viewModel::setMusicBackground,
                onDismiss = onDismiss,
                preview = { MusicBackgroundPreview(it, followLightTheme) },
            )
        }

        PreviewSheet.IMMERSIVE_LOOK -> {
            val immersiveLook by viewModel.immersiveLook.collectAsStateWithLifecycle()
            val followLightTheme by viewModel.followLightTheme.collectAsStateWithLifecycle()
            SettingsPreviewSheet(
                title = stringResource(R.string.player_appearance_immersive_look_title),
                options = ImmersiveArtworkLook.entries,
                selected = immersiveLook,
                label = { stringResource(immersiveLookLabel(it)) },
                onSelect = viewModel::setImmersiveLook,
                onDismiss = onDismiss,
                preview = {
                    MusicBackgroundPreview(
                        MusicPlayerBackgroundStyle.IMMERSIVE,
                        followLightTheme,
                        it,
                        ImmersiveLookPreviewHeight,
                        R.drawable.ic_flow_logo,
                    )
                },
            )
        }

        PreviewSheet.GESTURE -> {
            val gestureOverlay by viewModel.gestureOverlay.collectAsStateWithLifecycle()
            SettingsPreviewSheet(
                title = stringResource(R.string.player_appearance_gesture_overlay_title),
                subtitle = stringResource(R.string.player_appearance_gesture_overlay_subtitle),
                options = GestureOverlayStyle.entries,
                selected = gestureOverlay,
                label = { stringResource(gestureOverlayLabel(it)) },
                onSelect = viewModel::setGestureOverlay,
                onDismiss = onDismiss,
                preview = { GestureOverlayPreview(it) },
            )
        }

        PreviewSheet.SWIPE_LEFT, PreviewSheet.SWIPE_RIGHT -> {
            val miniBarSwipeLeft by viewModel.miniBarSwipeLeft.collectAsStateWithLifecycle()
            val miniBarSwipeRight by viewModel.miniBarSwipeRight.collectAsStateWithLifecycle()
            val left = sheet == PreviewSheet.SWIPE_LEFT
            SettingsPreviewSheet(
                title = stringResource(if (left) R.string.mini_bar_swipe_left else R.string.mini_bar_swipe_right),
                subtitle = stringResource(R.string.mini_bar_swipe_subtitle),
                options = MiniBarSwipeAction.entries,
                selected = if (left) miniBarSwipeLeft else miniBarSwipeRight,
                label = { stringResource(it.labelRes) },
                onSelect = { action -> if (left) viewModel.setMiniBarSwipeLeft(action) else viewModel.setMiniBarSwipeRight(action) },
                onDismiss = onDismiss,
                preview = { MiniBarSwipePreview(it, towardsLeft = left) },
            )
        }

        PreviewSheet.QUEUE_SWIPE_LEFT, PreviewSheet.QUEUE_SWIPE_RIGHT -> {
            val queueSwipeLeft by viewModel.queueSwipeLeft.collectAsStateWithLifecycle()
            val queueSwipeRight by viewModel.queueSwipeRight.collectAsStateWithLifecycle()
            val left = sheet == PreviewSheet.QUEUE_SWIPE_LEFT
            SettingsPreviewSheet(
                title = stringResource(if (left) R.string.queue_swipe_left else R.string.queue_swipe_right),
                subtitle = stringResource(R.string.queue_swipe_subtitle),
                options = QueueSwipeAction.entries,
                selected = if (left) queueSwipeLeft else queueSwipeRight,
                label = { stringResource(it.rowSwipe.labelRes) },
                onSelect = { action -> if (left) viewModel.setQueueSwipeLeft(action) else viewModel.setQueueSwipeRight(action) },
                onDismiss = onDismiss,
                preview = { QueueSwipePreview(it, towardsLeft = left) },
            )
        }

        PreviewSheet.PLAYER_BUTTONS -> {
            val playerButtons by viewModel.playerButtons.collectAsStateWithLifecycle()
            FullPlayerButtonsSheet(chosen = playerButtons, onChange = viewModel::setPlayerButtons, onDismiss = onDismiss)
        }

        PreviewSheet.LYRICS_ANIMATION -> {
            val style by viewModel.lyricsAnimationStyle.collectAsStateWithLifecycle()
            FlowChoiceDialog(
                title = stringResource(R.string.lyrics_animation),
                options =
                    LyricsAnimationStyle.entries.map {
                        FlowChoice(it, stringResource(lyricsAnimationLabel(it)), stringResource(lyricsAnimationDetail(it)))
                    },
                selected = style,
                onSelect = viewModel::setLyricsAnimationStyle,
                onDismiss = onDismiss,
            )
        }

        PreviewSheet.LYRICS_COLOUR -> {
            val colour by viewModel.lyricsColour.collectAsStateWithLifecycle()
            FlowChoiceDialog(
                title = stringResource(R.string.lyrics_colour),
                options =
                    LyricsColour.entries.map {
                        FlowChoice(it, stringResource(lyricsColourLabel(it)), stringResource(lyricsColourDetail(it)))
                    },
                selected = colour,
                onSelect = viewModel::setLyricsColour,
                onDismiss = onDismiss,
            )
        }

        PreviewSheet.ARTWORK_SOURCES -> {
            val sources by viewModel.animatedArtworkSources.collectAsStateWithLifecycle()
            ArtworkSourcesSheet(sources = sources, onChange = viewModel::setAnimatedArtworkSources, onDismiss = onDismiss)
        }

        null -> {
            Unit
        }
    }
}
