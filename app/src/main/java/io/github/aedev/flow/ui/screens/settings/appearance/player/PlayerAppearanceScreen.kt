package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP
import io.github.aedev.flow.data.local.DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP
import io.github.aedev.flow.data.local.FullscreenSidePanelWidth
import io.github.aedev.flow.data.local.IdleProgressBar
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.LyricsBackdrop
import io.github.aedev.flow.data.local.MAX_FULLSCREEN_SEEKBAR_PADDING_DP
import io.github.aedev.flow.data.local.MAX_PORTRAIT_SEEKBAR_PADDING_DP
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.MusicCoverTap
import io.github.aedev.flow.data.local.MusicPlainControlColors
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.ScrubPreviewStyle
import io.github.aedev.flow.data.local.SeekbarPaddingMode
import io.github.aedev.flow.data.local.ShortsPlayerUiMode
import io.github.aedev.flow.data.local.resolveSeekbarHorizontalPaddingDp
import io.github.aedev.flow.ui.components.musicplayer.common.canTurnLight
import io.github.aedev.flow.ui.components.musicplayer.controls.labelRes
import io.github.aedev.flow.ui.components.musicplayer.queue.labelRes
import io.github.aedev.flow.ui.components.musicplayer.queue.rowSwipe
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsGroupScope
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.slider
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.settings.toggleGroup
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.components.shared.labelRes
import io.github.aedev.flow.ui.screens.settings.index.PlayerAppearanceIndex
import kotlin.math.roundToInt

private const val SEEKBAR_STEP_DP = 4
private val PortraitSeekbarModes = listOf(SeekbarPaddingMode.SPACED, SeekbarPaddingMode.FULL_WIDTH, SeekbarPaddingMode.CUSTOM)
private val FullscreenSeekbarModes = listOf(SeekbarPaddingMode.FULL_WIDTH, SeekbarPaddingMode.DEFAULT, SeekbarPaddingMode.CUSTOM)

/**
 * How the players look: seek bar, music background, video player surfaces, Shorts overlay and the
 * mini player. What the players do — gestures, speeds, autoplay — lives under Player & playback.
 */
@Composable
internal fun PlayerAppearanceScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val sliderStyle by viewModel.sliderStyle.collectAsStateWithLifecycle()
    val lyricsOnCover by viewModel.lyricsOnCover.collectAsStateWithLifecycle()
    val portraitMode by viewModel.portraitSeekbarMode.collectAsStateWithLifecycle()
    val portraitCustom by viewModel.portraitSeekbarCustom.collectAsStateWithLifecycle()
    val fullscreenMode by viewModel.fullscreenSeekbarMode.collectAsStateWithLifecycle()
    val fullscreenCustom by viewModel.fullscreenSeekbarCustom.collectAsStateWithLifecycle()
    val idleProgressBar by viewModel.idleProgressBar.collectAsStateWithLifecycle()
    val scrubPreview by viewModel.scrubPreview.collectAsStateWithLifecycle()
    val frameStep by viewModel.frameStepButtons.collectAsStateWithLifecycle()
    val musicBackground by viewModel.musicBackground.collectAsStateWithLifecycle()
    val buttonStyle by viewModel.musicButtonStyle.collectAsStateWithLifecycle()
    val immersiveLook by viewModel.immersiveLook.collectAsStateWithLifecycle()
    val behindArt by viewModel.immersiveBehindArt.collectAsStateWithLifecycle()
    val hideMusicArtwork by viewModel.hideMusicArtwork.collectAsStateWithLifecycle()
    val followLightTheme by viewModel.followLightTheme.collectAsStateWithLifecycle()
    val artworkControlColors by viewModel.artworkControlColors.collectAsStateWithLifecycle()
    val animatedArtwork by viewModel.animatedArtwork.collectAsStateWithLifecycle()
    val artworkSources by viewModel.animatedArtworkSources.collectAsStateWithLifecycle()
    val musicVideoArtwork by viewModel.musicVideoArtworkOptions.collectAsStateWithLifecycle()
    val plainControlColors by viewModel.plainControlColors.collectAsStateWithLifecycle()
    val playerButtons by viewModel.playerButtons.collectAsStateWithLifecycle()
    val musicMini = rememberMusicMiniSettings(viewModel)
    val adaptiveSize by viewModel.adaptivePlayerSize.collectAsStateWithLifecycle()
    val pictureSize by viewModel.fullscreenPictureSize.collectAsStateWithLifecycle()
    val scrollAway by viewModel.playerScrollAway.collectAsStateWithLifecycle()
    val ambientMode by viewModel.ambientMode.collectAsStateWithLifecycle()
    val ambientGlow by viewModel.ambientGlow.collectAsStateWithLifecycle()
    val immersiveGlow by viewModel.immersiveGlow.collectAsStateWithLifecycle()
    val videoArtworkColors by viewModel.videoArtworkColors.collectAsStateWithLifecycle()
    val paidPromotion by viewModel.paidPromotionLabel.collectAsStateWithLifecycle()
    val groupedQuality by viewModel.groupedQualitySelector.collectAsStateWithLifecycle()
    val gestureOverlay by viewModel.gestureOverlay.collectAsStateWithLifecycle()
    val shortsUi by viewModel.shortsUiMode.collectAsStateWithLifecycle()
    val miniPlayerScale by viewModel.miniPlayerScale.collectAsStateWithLifecycle()
    val miniPlayerSkip by viewModel.miniPlayerSkip.collectAsStateWithLifecycle()
    val miniPlayerNextPrev by viewModel.miniPlayerNextPrev.collectAsStateWithLifecycle()
    val miniBarSwipeLeft by viewModel.miniBarSwipeLeft.collectAsStateWithLifecycle()
    val miniBarSwipeRight by viewModel.miniBarSwipeRight.collectAsStateWithLifecycle()
    val queueSwipeLeft by viewModel.queueSwipeLeft.collectAsStateWithLifecycle()
    val queueSwipeRight by viewModel.queueSwipeRight.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<PreviewSheet?>(null) }

    val portraitPadding =
        resolveSeekbarHorizontalPaddingDp(
            portraitMode,
            portraitCustom,
            DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP,
            MAX_PORTRAIT_SEEKBAR_PADDING_DP,
        )
    val fullscreenPadding =
        resolveSeekbarHorizontalPaddingDp(
            fullscreenMode,
            fullscreenCustom,
            DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP,
            MAX_FULLSCREEN_SEEKBAR_PADDING_DP,
        )
    val portraitOptions = PortraitSeekbarModes.map { FlowToggleOption(it, stringResource(seekbarModeLabel(it))) }
    val fullscreenOptions = FullscreenSeekbarModes.map { FlowToggleOption(it, stringResource(seekbarModeLabel(it))) }
    val idleProgressOptions =
        listOf(
            FlowToggleOption(IdleProgressBar.ON_VIDEO, stringResource(R.string.player_appearance_idle_progress_on_video)),
            FlowToggleOption(IdleProgressBar.BELOW_VIDEO, stringResource(R.string.player_appearance_idle_progress_below)),
            FlowToggleOption(IdleProgressBar.OFF, stringResource(R.string.player_appearance_idle_progress_off)),
        )
    val scrubOptions =
        listOf(
            FlowToggleOption(ScrubPreviewStyle.STRIP, stringResource(R.string.player_appearance_scrub_preview_strip)),
            FlowToggleOption(ScrubPreviewStyle.FRAME, stringResource(R.string.player_appearance_scrub_preview_frame)),
        )
    val coverTapOptions =
        listOf(
            FlowToggleOption(MusicCoverTap.FULLSCREEN, stringResource(R.string.player_appearance_cover_tap_fullscreen)),
            FlowToggleOption(MusicCoverTap.IMMERSIVE, stringResource(R.string.player_appearance_cover_tap_immersive)),
            FlowToggleOption(MusicCoverTap.NOTHING, stringResource(R.string.player_appearance_cover_tap_nothing)),
        )
    val lyricsBackdropOptions =
        listOf(
            FlowToggleOption(LyricsBackdrop.HIDE_ART, stringResource(R.string.player_appearance_lyrics_backdrop_hide)),
            FlowToggleOption(LyricsBackdrop.DIM_ART, stringResource(R.string.player_appearance_lyrics_backdrop_dim)),
        )
    val buttonStyleOptions =
        listOf(
            FlowToggleOption(MusicButtonStyle.MODERN, stringResource(R.string.player_appearance_button_style_modern)),
            FlowToggleOption(MusicButtonStyle.CLASSIC, stringResource(R.string.player_appearance_button_style_classic)),
            FlowToggleOption(MusicButtonStyle.VINTAGE, stringResource(R.string.player_appearance_button_style_vintage)),
        )
    val shortsOptions = ShortsPlayerUiMode.entries.map { FlowToggleOption(it, stringResource(shortsUiModeLabel(it))) }
    val plainControlOptions =
        listOf(
            FlowToggleOption(
                MusicPlainControlColors.MONOCHROME,
                stringResource(R.string.player_appearance_plain_control_colors_monochrome),
            ),
            FlowToggleOption(MusicPlainControlColors.APP_THEME, stringResource(R.string.player_appearance_plain_control_colors_app)),
        )
    val ambientMotionOptions =
        listOf(
            FlowToggleOption(false, stringResource(R.string.player_settings_ambient_motion_smooth)),
            FlowToggleOption(true, stringResource(R.string.player_settings_ambient_motion_responsive)),
        )
    val sidePanelOptions = FullscreenSidePanelWidth.entries.map { FlowToggleOption(it, stringResource(sidePanelWidthLabel(it))) }
    val miniPlayerOptions = MiniPlayerSize.entries.map { FlowToggleOption(it, stringResource(miniPlayerSizeLabel(it))) }
    val portraitSummary = stringResource(R.string.player_fullscreen_seekbar_width_subtitle, portraitPadding)
    val fullscreenSummary = stringResource(R.string.player_fullscreen_seekbar_width_subtitle, fullscreenPadding)
    val sliderLabel = stringResource(sliderStyleLabel(sliderStyle))
    val backgroundLabel = stringResource(musicBackgroundLabel(musicBackground))
    val lookLabel = stringResource(immersiveLookLabel(immersiveLook))
    val behindArtLabel = stringResource(immersiveBehindArtLabel(behindArt))
    val pictureSizeLabel = stringResource(pictureSizeLabel(pictureSize))
    val gestureLabel = stringResource(gestureOverlayLabel(gestureOverlay))
    val swipeLeftLabel = stringResource(miniBarSwipeLeft.labelRes)
    val swipeRightLabel = stringResource(miniBarSwipeRight.labelRes)
    val queueSwipeLeftLabel = stringResource(queueSwipeLeft.rowSwipe.labelRes)
    val queueSwipeRightLabel = stringResource(queueSwipeRight.rowSwipe.labelRes)
    val playerButtonNames = playerButtons.map { stringResource(it.labelRes()) }
    val playerButtonsLabel = playerButtonNames.joinToString(", ").ifEmpty { stringResource(R.string.player_appearance_mini_buttons_none) }
    val lyricsOptions = rememberLyricsLookOptions()
    val artworkOptions = rememberArtworkOptions()

    SettingsPage(
        title = stringResource(R.string.player_appearance_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "player_appearance.seek_bar", header = R.string.settings_section_seek_bar) {
            nav(PlayerAppearanceIndex.sliderStyle, value = sliderLabel, onClick = { sheet = PreviewSheet.SLIDER })
            toggleGroup(
                PlayerAppearanceIndex.portraitWidth,
                portraitOptions,
                portraitMode,
                viewModel::setPortraitSeekbarMode,
                summary = portraitSummary,
                preview = { SeekbarWidthPreview(portraitPadding.dp) },
            )
            if (portraitMode == SeekbarPaddingMode.CUSTOM) {
                seekbarSlider(
                    PlayerAppearanceIndex.portraitCustom,
                    portraitCustom,
                    MAX_PORTRAIT_SEEKBAR_PADDING_DP,
                    viewModel::setPortraitSeekbarCustom,
                )
            }
            toggleGroup(
                PlayerAppearanceIndex.fullscreenWidth,
                fullscreenOptions,
                fullscreenMode,
                viewModel::setFullscreenSeekbarMode,
                summary = fullscreenSummary,
                preview = { SeekbarWidthPreview(fullscreenPadding.dp) },
            )
            if (fullscreenMode == SeekbarPaddingMode.CUSTOM) {
                seekbarSlider(
                    PlayerAppearanceIndex.fullscreenCustom,
                    fullscreenCustom,
                    MAX_FULLSCREEN_SEEKBAR_PADDING_DP,
                    viewModel::setFullscreenSeekbarCustom,
                )
            }
            toggleGroup(PlayerAppearanceIndex.idleProgressBar, idleProgressOptions, idleProgressBar, viewModel::setIdleProgressBar)
            toggleGroup(PlayerAppearanceIndex.scrubPreview, scrubOptions, scrubPreview, viewModel::setScrubPreview)
            switch(PlayerAppearanceIndex.frameStep, frameStep, viewModel::setFrameStepButtons)
        }
        group(key = "player_appearance.music", header = R.string.settings_section_music_player) {
            nav(PlayerAppearanceIndex.musicBackground, value = backgroundLabel, onClick = { sheet = PreviewSheet.BACKGROUND })
            if (musicBackground.canTurnLight) {
                switch(PlayerAppearanceIndex.followLightTheme, followLightTheme, viewModel::setFollowLightTheme)
            }
            if (musicBackground == MusicPlayerBackgroundStyle.IMMERSIVE) {
                nav(
                    PlayerAppearanceIndex.immersiveLook,
                    value = lookLabel,
                    onClick = { sheet = PreviewSheet.IMMERSIVE_LOOK },
                )
                if (immersiveLook != ImmersiveArtworkLook.FILL) {
                    switch(PlayerAppearanceIndex.immersiveShade, viewModel.immersiveShade, viewModel::setImmersiveShade)
                }
                if (immersiveLook == ImmersiveArtworkLook.REFLECTION) {
                    switch(
                        PlayerAppearanceIndex.immersiveMovingReflection,
                        viewModel.immersiveMovingReflection,
                        viewModel::setImmersiveMovingReflection,
                    )
                }
                nav(
                    PlayerAppearanceIndex.immersiveBehindArt,
                    value = behindArtLabel,
                    onClick = { sheet = PreviewSheet.BEHIND_ART },
                )
            }
            switch(PlayerAppearanceIndex.hideTitle, viewModel.hideTitle, viewModel::setHideTitle)
            switch(PlayerAppearanceIndex.accentTitle, viewModel.accentTitle, viewModel::setAccentTitle)
            switch(PlayerAppearanceIndex.lyricsOnCover, viewModel.lyricsOnCover, viewModel::setLyricsOnCover)
            if (musicBackground == MusicPlayerBackgroundStyle.IMMERSIVE && lyricsOnCover) {
                toggleGroup(
                    PlayerAppearanceIndex.lyricsBackdrop,
                    lyricsBackdropOptions,
                    viewModel.lyricsBackdrop,
                    viewModel::setLyricsBackdrop,
                )
            }
            switch(PlayerAppearanceIndex.lyricLine, viewModel.lyricLine, viewModel::setLyricLine)
            toggleGroup(PlayerAppearanceIndex.musicCoverTap, coverTapOptions, viewModel.musicCoverTap, viewModel::setMusicCoverTap)
            switch(PlayerAppearanceIndex.hideMusicArtwork, hideMusicArtwork, viewModel::setHideMusicArtwork)
            animatedArtworkRows(
                viewModel = viewModel,
                enabled = animatedArtwork,
                sources = artworkSources,
                musicVideo = musicVideoArtwork,
                options = artworkOptions,
                onOpenSources = { sheet = PreviewSheet.ARTWORK_SOURCES },
            )
            switch(PlayerAppearanceIndex.musicKeepScreenOn, viewModel.musicKeepScreenOn, viewModel::setMusicKeepScreenOn)
            switch(PlayerAppearanceIndex.artworkControlColors, artworkControlColors, viewModel::setArtworkControlColors)
            if (!artworkControlColors) {
                toggleGroup(
                    PlayerAppearanceIndex.plainControlColors,
                    plainControlOptions,
                    plainControlColors,
                    viewModel::setPlainControlColors,
                )
            }
            toggleGroup(
                PlayerAppearanceIndex.musicButtonStyle,
                buttonStyleOptions,
                viewModel.musicButtonStyle,
                viewModel::setMusicButtonStyle,
            )
            if (buttonStyle == MusicButtonStyle.MODERN) {
                switch(PlayerAppearanceIndex.splitTransport, viewModel.splitTransport, viewModel::setSplitTransport)
            }
            if (buttonStyle == MusicButtonStyle.CLASSIC) {
                switch(PlayerAppearanceIndex.classicPlainPlay, viewModel.classicPlainPlay, viewModel::setClassicPlainPlay)
            }
            nav(PlayerAppearanceIndex.playerButtons, value = playerButtonsLabel, onClick = { sheet = PreviewSheet.PLAYER_BUTTONS })
            nav(PlayerAppearanceIndex.queueSwipeLeft, value = queueSwipeLeftLabel, onClick = { sheet = PreviewSheet.QUEUE_SWIPE_LEFT })
            nav(PlayerAppearanceIndex.queueSwipeRight, value = queueSwipeRightLabel, onClick = { sheet = PreviewSheet.QUEUE_SWIPE_RIGHT })
        }
        musicMiniGroup(musicMini, viewModel)
        lyricsLookGroup(
            viewModel,
            lyricsOptions,
            onAnimationClick = { sheet = PreviewSheet.LYRICS_ANIMATION },
            onColourClick = { sheet = PreviewSheet.LYRICS_COLOUR },
        )
        group(key = "player_appearance.video", header = R.string.settings_section_video_player) {
            switch(PlayerAppearanceIndex.adaptiveSize, adaptiveSize, viewModel::setAdaptivePlayerSize)
            nav(PlayerAppearanceIndex.fullscreenPictureSize, value = pictureSizeLabel, onClick = { sheet = PreviewSheet.PICTURE_SIZE })
            switch(PlayerAppearanceIndex.scrollAway, scrollAway, viewModel::setPlayerScrollAway)
            switch(PlayerAppearanceIndex.ambientMode, ambientMode, viewModel::setAmbientMode)
            switch(PlayerAppearanceIndex.ambientGlow, ambientGlow, viewModel::setAmbientGlow)
            switch(PlayerAppearanceIndex.immersiveGlow, immersiveGlow, viewModel::setImmersiveGlow, enabled = ambientGlow)
            switch(
                PlayerAppearanceIndex.immersiveScrollDim,
                viewModel.immersiveScrollDim,
                viewModel::setImmersiveScrollDim,
                enabled = ambientGlow && immersiveGlow,
            )
            switch(
                PlayerAppearanceIndex.glowInBatterySaver,
                viewModel.glowInBatterySaver,
                viewModel::setGlowInBatterySaver,
                enabled = ambientGlow,
            )
            toggleGroup(
                PlayerAppearanceIndex.ambientMotion,
                ambientMotionOptions,
                viewModel.ambientResponsive,
                viewModel::setAmbientResponsive,
                enabled = ambientMode || ambientGlow,
            )
            switch(PlayerAppearanceIndex.videoArtworkColors, videoArtworkColors, viewModel::setVideoArtworkColors)
            switch(PlayerAppearanceIndex.groupedQuality, groupedQuality, viewModel::setGroupedQualitySelector)
            switch(PlayerAppearanceIndex.paidPromotion, paidPromotion, viewModel::setPaidPromotionLabel)
            nav(PlayerAppearanceIndex.gestureOverlay, value = gestureLabel, onClick = { sheet = PreviewSheet.GESTURE })
            toggleGroup(
                PlayerAppearanceIndex.sidePanelWidth,
                sidePanelOptions,
                viewModel.fullscreenSidePanelWidth,
                viewModel::setFullscreenSidePanelWidth,
            )
        }
        group(key = "player_appearance.shorts", header = R.string.content_settings_header_shorts) {
            toggleGroup(PlayerAppearanceIndex.shortsUi, shortsOptions, shortsUi, viewModel::setShortsUiMode)
        }
        group(key = "player_appearance.mini_player", header = R.string.settings_section_mini_player) {
            toggleGroup(
                PlayerAppearanceIndex.miniPlayerSize,
                miniPlayerOptions,
                MiniPlayerSize.nearest(miniPlayerScale),
                viewModel::setMiniPlayerSize,
            )
            switch(PlayerAppearanceIndex.miniPlayerSkip, miniPlayerSkip, viewModel::setMiniPlayerSkip)
            switch(PlayerAppearanceIndex.miniPlayerNextPrev, miniPlayerNextPrev, viewModel::setMiniPlayerNextPrev)
            switch(PlayerAppearanceIndex.miniPlayerQueue, viewModel.miniPlayerQueue, viewModel::setMiniPlayerQueue)
            nav(
                PlayerAppearanceIndex.miniBarSwipeLeft,
                value = swipeLeftLabel,
                onClick = { sheet = PreviewSheet.SWIPE_LEFT },
            )
            nav(
                PlayerAppearanceIndex.miniBarSwipeRight,
                value = swipeRightLabel,
                onClick = { sheet = PreviewSheet.SWIPE_RIGHT },
            )
        }
    }

    MusicMiniSheets(musicMini, viewModel)
    PlayerAppearanceSheets(sheet, viewModel, onDismiss = { sheet = null })
}

private fun SettingsGroupScope.seekbarSlider(
    entry: SettingEntry,
    value: Int,
    max: Int,
    onCommit: (Int) -> Unit,
) = slider(
    entry = entry,
    value = value.toFloat(),
    onValueCommitted = { committed ->
        onCommit(((committed / SEEKBAR_STEP_DP).roundToInt() * SEEKBAR_STEP_DP).coerceIn(0, max))
    },
    valueRange = 0f..max.toFloat(),
    steps = max / SEEKBAR_STEP_DP - 1,
    valueLabel = { stringResource(R.string.player_fullscreen_seekbar_width_value, it.roundToInt()) },
)
