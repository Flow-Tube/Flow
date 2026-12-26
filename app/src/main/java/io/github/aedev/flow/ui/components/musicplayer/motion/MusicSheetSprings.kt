package io.github.aedev.flow.ui.components.musicplayer.motion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import io.github.aedev.flow.data.local.PlayerSheetSpeed

/** Fast keeps every damping and multiplies stiffness, so the sheet moves the same way in two thirds of the time. */
internal const val FAST_SHEET_STIFFNESS_SCALE = 2.25f

private const val SHEET_DAMPING = 0.85f
private const val SHEET_STIFFNESS = 380f

internal fun PlayerSheetSpeed.stiffnessScale(): Float =
    when (this) {
        PlayerSheetSpeed.STANDARD -> 1f
        PlayerSheetSpeed.FAST -> FAST_SHEET_STIFFNESS_SCALE
    }

/** Opening and the first placement of the sheet. */
internal fun musicSheetDefaultSpring(speed: PlayerSheetSpeed): SpringSpec<Float> =
    spring(dampingRatio = SHEET_DAMPING, stiffness = SHEET_STIFFNESS * speed.stiffnessScale())

/** Settling into the mini bar, with the damping of the gesture that let it go. */
internal fun musicSheetSettleSpring(
    dampingRatio: Float,
    speed: PlayerSheetSpeed,
): SpringSpec<Float> = spring(dampingRatio = dampingRatio, stiffness = Spring.StiffnessLow * speed.stiffnessScale())
