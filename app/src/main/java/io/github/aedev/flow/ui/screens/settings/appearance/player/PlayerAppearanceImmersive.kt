package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.ImmersiveBehindArt
import io.github.aedev.flow.data.local.ReflectionMotion
import io.github.aedev.flow.ui.components.musicplayer.full.liveReflectionSupported
import io.github.aedev.flow.ui.components.settings.SettingsGroupScope
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.settings.toggleGroup
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.screens.settings.index.PlayerAppearanceIndex

/** What the Immersive rows show, resolved once per screen. */
@Immutable
internal class ImmersiveLabels(
    val look: String,
    val behindArt: String,
    val motions: List<FlowToggleOption<ReflectionMotion>>,
)

@Composable
internal fun rememberImmersiveLabels(
    look: ImmersiveArtworkLook,
    behindArt: ImmersiveBehindArt,
): ImmersiveLabels =
    ImmersiveLabels(
        look = stringResource(immersiveLookLabel(look)),
        behindArt = stringResource(immersiveBehindArtLabel(behindArt)),
        motions =
            ReflectionMotion.entries
                .filter { it != ReflectionMotion.REAL_TIME || liveReflectionSupported }
                .map { FlowToggleOption(it, stringResource(reflectionMotionLabel(it))) },
    )

private fun reflectionMotionLabel(motion: ReflectionMotion): Int =
    when (motion) {
        ReflectionMotion.OFF -> R.string.player_appearance_moving_reflection_off
        ReflectionMotion.SLOW -> R.string.player_appearance_moving_reflection_slow
        ReflectionMotion.REAL_TIME -> R.string.player_appearance_moving_reflection_real_time
    }

/** The Immersive Artwork background's own rows: its look, what that look can change, and what is behind the art. */
internal fun SettingsGroupScope.immersiveRows(
    viewModel: PlayerAppearanceViewModel,
    look: ImmersiveArtworkLook,
    labels: ImmersiveLabels,
    onLookClick: () -> Unit,
    onBehindArtClick: () -> Unit,
) {
    nav(PlayerAppearanceIndex.immersiveLook, value = labels.look, onClick = onLookClick)
    if (look != ImmersiveArtworkLook.FILL) {
        switch(PlayerAppearanceIndex.immersiveShade, viewModel.immersiveShade, viewModel::setImmersiveShade)
    }
    if (look == ImmersiveArtworkLook.REFLECTION) {
        toggleGroup(
            PlayerAppearanceIndex.immersiveMovingReflection,
            labels.motions,
            viewModel.reflectionMotion,
            viewModel::setReflectionMotion,
        )
        switch(PlayerAppearanceIndex.reflectionBlur, viewModel.reflectionBlur, viewModel::setReflectionBlur)
    }
    nav(PlayerAppearanceIndex.immersiveBehindArt, value = labels.behindArt, onClick = onBehindArtClick)
}
