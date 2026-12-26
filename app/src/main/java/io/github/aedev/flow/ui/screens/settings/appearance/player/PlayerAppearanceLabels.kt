package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.annotation.StringRes
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.FullscreenPictureSize
import io.github.aedev.flow.data.local.FullscreenSidePanelWidth
import io.github.aedev.flow.data.local.GestureOverlayStyle
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.ImmersiveBehindArt
import io.github.aedev.flow.data.local.MiniBarBackground
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.SeekbarPaddingMode
import io.github.aedev.flow.data.local.ShortsPlayerUiMode
import io.github.aedev.flow.data.local.SliderStyle

/**
 * Enum names predate the current slider drawings: SQUIGGLY draws the wave and EXPRESSIVE_WAVY the
 * squiggle, and stored preferences hold the old names, so the labels map across on purpose.
 */
@StringRes
internal fun sliderStyleLabel(style: SliderStyle): Int =
    when (style) {
        SliderStyle.DEFAULT -> R.string.style_default
        SliderStyle.THICK -> R.string.style_thick
        SliderStyle.COMPACT -> R.string.style_compact
        SliderStyle.SQUIGGLY -> R.string.style_wavy
        SliderStyle.EXPRESSIVE_WAVY -> R.string.style_squiggly
        SliderStyle.SLIM -> R.string.style_slim
    }

@StringRes
internal fun immersiveLookLabel(look: ImmersiveArtworkLook): Int =
    when (look) {
        ImmersiveArtworkLook.FILL -> R.string.player_appearance_immersive_look_fill
        ImmersiveArtworkLook.WHOLE_COVER -> R.string.player_appearance_immersive_look_whole_cover
        ImmersiveArtworkLook.REFLECTION -> R.string.player_appearance_immersive_look_reflection
        ImmersiveArtworkLook.FADE -> R.string.player_appearance_immersive_look_fade
        ImmersiveArtworkLook.AMBIENT -> R.string.player_appearance_immersive_look_ambient
    }

@StringRes
internal fun immersiveBehindArtLabel(behind: ImmersiveBehindArt): Int =
    when (behind) {
        ImmersiveBehindArt.BLUR -> R.string.player_appearance_behind_art_blur
        ImmersiveBehindArt.COVER_COLOURS -> R.string.player_appearance_behind_art_colours
        ImmersiveBehindArt.PLAIN -> R.string.player_appearance_behind_art_plain
        ImmersiveBehindArt.LIQUID -> R.string.player_appearance_behind_art_liquid
        ImmersiveBehindArt.BLUR_GRADIENT -> R.string.player_appearance_behind_art_blur_gradient
    }

@StringRes
internal fun immersiveBehindArtDetail(behind: ImmersiveBehindArt): Int =
    when (behind) {
        ImmersiveBehindArt.BLUR -> R.string.player_appearance_behind_art_blur_detail
        ImmersiveBehindArt.COVER_COLOURS -> R.string.player_appearance_behind_art_colours_detail
        ImmersiveBehindArt.PLAIN -> R.string.player_appearance_behind_art_plain_detail
        ImmersiveBehindArt.LIQUID -> R.string.player_appearance_behind_art_liquid_detail
        ImmersiveBehindArt.BLUR_GRADIENT -> R.string.player_appearance_behind_art_blur_gradient_detail
    }

/** The Immersive looks in the order the picker lists them. */
internal val ImmersiveLookOrder =
    listOf(
        ImmersiveArtworkLook.FILL,
        ImmersiveArtworkLook.FADE,
        ImmersiveArtworkLook.AMBIENT,
        ImmersiveArtworkLook.WHOLE_COVER,
        ImmersiveArtworkLook.REFLECTION,
    )

@StringRes
internal fun musicBackgroundLabel(style: MusicPlayerBackgroundStyle): Int =
    when (style) {
        MusicPlayerBackgroundStyle.BLUR_GRADIENT -> R.string.player_background_style_blur_gradient
        MusicPlayerBackgroundStyle.BLUR -> R.string.player_background_style_blur
        MusicPlayerBackgroundStyle.GRADIENT -> R.string.player_background_style_gradient
        MusicPlayerBackgroundStyle.IMMERSIVE -> R.string.player_background_style_immersive
        MusicPlayerBackgroundStyle.DEFAULT -> R.string.player_background_style_default
        MusicPlayerBackgroundStyle.COLOR -> R.string.player_background_style_color
        MusicPlayerBackgroundStyle.COVER_COLOURS -> R.string.player_background_style_cover_colours
        MusicPlayerBackgroundStyle.MOVING_COLOURS -> R.string.player_background_style_moving_colours
        MusicPlayerBackgroundStyle.LIQUID -> R.string.player_background_style_liquid
        MusicPlayerBackgroundStyle.SHAPES -> R.string.player_background_style_shapes
        MusicPlayerBackgroundStyle.BLACK -> R.string.player_background_style_black
    }

@StringRes
internal fun shortsUiModeLabel(mode: ShortsPlayerUiMode): Int =
    when (mode) {
        ShortsPlayerUiMode.DEFAULT -> R.string.shorts_player_ui_default
        ShortsPlayerUiMode.SIMPLE -> R.string.shorts_player_ui_simple
        ShortsPlayerUiMode.IMPRESSIVE -> R.string.shorts_player_ui_impressive
    }

@StringRes
internal fun gestureOverlayLabel(style: GestureOverlayStyle): Int =
    when (style) {
        GestureOverlayStyle.CIRCULAR -> R.string.gesture_overlay_style_circular
        GestureOverlayStyle.VERTICAL -> R.string.gesture_overlay_style_vertical
        GestureOverlayStyle.HORIZONTAL -> R.string.gesture_overlay_style_horizontal
        GestureOverlayStyle.MINIMAL -> R.string.gesture_overlay_style_minimal
        GestureOverlayStyle.SLIM -> R.string.gesture_overlay_style_slim
    }

@StringRes
internal fun seekbarModeLabel(mode: SeekbarPaddingMode): Int =
    when (mode) {
        SeekbarPaddingMode.FULL_WIDTH -> R.string.player_fullscreen_seekbar_width_full
        SeekbarPaddingMode.SPACED -> R.string.player_portrait_seekbar_width_spaced
        SeekbarPaddingMode.DEFAULT -> R.string.player_fullscreen_seekbar_width_default
        SeekbarPaddingMode.CUSTOM -> R.string.player_fullscreen_seekbar_width_custom
    }

@StringRes
internal fun pictureSizeLabel(size: FullscreenPictureSize): Int =
    when (size) {
        FullscreenPictureSize.FIT -> R.string.resize_fit
        FullscreenPictureSize.FILL -> R.string.resize_fill
        FullscreenPictureSize.ZOOM -> R.string.resize_zoom
        FullscreenPictureSize.LAST_USED -> R.string.player_picture_size_last_used
    }

@StringRes
internal fun pictureSizeDetail(size: FullscreenPictureSize): Int =
    when (size) {
        FullscreenPictureSize.FIT -> R.string.player_picture_size_fit_detail
        FullscreenPictureSize.FILL -> R.string.player_picture_size_fill_detail
        FullscreenPictureSize.ZOOM -> R.string.player_fullscreen_zoom_to_fill_subtitle
        FullscreenPictureSize.LAST_USED -> R.string.player_picture_size_last_used_detail
    }

@StringRes
internal fun sidePanelWidthLabel(width: FullscreenSidePanelWidth): Int =
    when (width) {
        FullscreenSidePanelWidth.NARROW -> R.string.player_side_panel_width_narrow
        FullscreenSidePanelWidth.SMALL -> R.string.player_side_panel_width_small
        FullscreenSidePanelWidth.DEFAULT -> R.string.player_side_panel_width_default
        FullscreenSidePanelWidth.WIDE -> R.string.player_side_panel_width_wide
    }

@StringRes
internal fun miniPlayerSizeLabel(size: MiniPlayerSize): Int =
    when (size) {
        MiniPlayerSize.SMALL -> R.string.mini_player_small
        MiniPlayerSize.NORMAL -> R.string.mini_player_normal
        MiniPlayerSize.LARGE -> R.string.mini_player_large
    }

@StringRes
internal fun miniBackgroundLabel(background: MiniBarBackground): Int =
    when (background) {
        MiniBarBackground.TINTED -> R.string.mini_background_tinted
        MiniBarBackground.VIVID -> R.string.mini_background_vivid
        MiniBarBackground.APP_THEME -> R.string.mini_background_app_theme
        MiniBarBackground.COVER_COLOURS -> R.string.mini_background_cover_colours
        MiniBarBackground.BLACK -> R.string.mini_background_black
        MiniBarBackground.OUTLINED -> R.string.mini_background_outlined
    }
