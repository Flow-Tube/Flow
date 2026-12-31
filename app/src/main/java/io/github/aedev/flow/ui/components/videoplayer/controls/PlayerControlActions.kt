package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.runtime.Immutable

@Immutable
internal data class PlayerControlActions(
    val onPlayPause: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onStepFrame: (forward: Boolean) -> Unit = {},
    val onBack: () -> Unit = {},
    val onSettingsClick: () -> Unit = {},
    val onQualityClick: () -> Unit = {},
    val onSpeedClick: () -> Unit = {},
    val onVideoDelayClick: (() -> Unit)? = null,
    val onFullscreenClick: () -> Unit = {},
    val onResizeClick: () -> Unit = {},
    val onPipClick: () -> Unit = {},
    val onChapterClick: () -> Unit = {},
    val onQueueClick: () -> Unit = {},
    val onDescriptionClick: () -> Unit = {},
    val onSubtitleClick: () -> Unit = {},
    val onSubtitleLongClick: () -> Unit = {},
    val onAutoplayToggle: (Boolean) -> Unit = {},
    val onSbSubmitClick: () -> Unit = {},
    val onSponsorBlockToggle: (off: Boolean) -> Unit = {},
    val onCastClick: () -> Unit = {},
    val onSoundOnlyToggle: (soundOnly: Boolean) -> Unit = {},
    val onLiveClick: () -> Unit = {},
    val onLiveChatClick: () -> Unit = {},
    val onCommentsClick: () -> Unit = {},
    val onLikeClick: () -> Unit = {},
    val onDislikeClick: () -> Unit = {},
    val onSaveClick: () -> Unit = {},
    val onShareClick: () -> Unit = {},
    val onSleepTimerClick: () -> Unit = {},
    /** Null where the picture cannot be saved: sound only and the 360° view. */
    val onSaveFrame: (() -> Unit)? = null,
    val onToggleRemainingTime: () -> Unit = {},
    val onTouchLockToggle: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onScrubbingChange: (Boolean) -> Unit = {},
)
