package io.github.aedev.flow.ui.screens.settings.appearance

import androidx.annotation.StringRes
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.LoadingAnimation
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.platform.AppUiMode
import io.github.aedev.flow.ui.theme.ThemeVariant
import io.github.aedev.flow.util.AppIcons
import io.github.aedev.flow.util.LauncherIcon

@StringRes
internal fun themeVariantLabel(variant: ThemeVariant): Int =
    when (variant) {
        ThemeVariant.LIGHT -> R.string.appearance_variant_light
        ThemeVariant.DARK -> R.string.appearance_variant_dark
        ThemeVariant.AMOLED -> R.string.appearance_variant_amoled
    }

/** Every alias in manifest order; the order and the set come from [AppIcons], never from this file. */
internal val appIconOptions: List<LauncherIcon>
    get() = AppIcons.ALL

internal fun appIconOption(suffix: String): LauncherIcon = AppIcons.icon(suffix)

@StringRes
internal fun loadingAnimationLabel(animation: LoadingAnimation): Int =
    when (animation) {
        LoadingAnimation.PULSE -> R.string.loading_animation_pulse
        LoadingAnimation.SUBTLE_PULSE -> R.string.loading_animation_subtle_pulse
        LoadingAnimation.SHIMMER -> R.string.loading_animation_shimmer
    }

@StringRes
internal fun interfaceModeLabel(mode: AppUiMode): Int =
    when (mode) {
        AppUiMode.AUTOMATIC -> R.string.interface_mode_automatic
        AppUiMode.MOBILE -> R.string.interface_mode_mobile
        AppUiMode.TV -> R.string.interface_mode_tv
    }

@StringRes
internal fun interfaceModeSummary(mode: AppUiMode): Int =
    when (mode) {
        AppUiMode.AUTOMATIC -> R.string.interface_mode_automatic_summary
        AppUiMode.MOBILE -> R.string.interface_mode_mobile_summary
        AppUiMode.TV -> R.string.interface_mode_tv_summary
    }

@StringRes
internal fun playlistCardColourLabel(colour: PlaylistCardColour): Int =
    when (colour) {
        PlaylistCardColour.ARTWORK -> R.string.settings_playlist_card_colour_artwork
        PlaylistCardColour.SOFT -> R.string.settings_playlist_card_colour_soft
        PlaylistCardColour.THEME -> R.string.settings_playlist_card_colour_theme
    }
