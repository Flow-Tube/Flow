package io.github.aedev.flow.ui.screens.settings.playback

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LabelOff
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowReorderButtons
import io.github.aedev.flow.ui.components.shared.FlowSheetHeader
import io.github.aedev.flow.ui.components.shared.FlowSwitch
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation
import io.github.aedev.flow.ui.components.shared.ReorderHandle
import io.github.aedev.flow.ui.components.shared.rememberFlowSheetState
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction
import io.github.aedev.flow.ui.components.videoplayer.info.WatchActionOrder
import sh.calvin.reorderable.ReorderableColumn

private val RowPadding = 24.dp
private val RowVerticalPadding = 16.dp
private val IconSpacing = 16.dp
private val SheetBottomSpacing = 16.dp

/**
 * The buttons under a video in the order they appear. Rows drag by their handle, TalkBack users
 * get Move up and Move down instead, and each button can be switched off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchActionsSheet(
    viewModel: PlaybackSettingsViewModel,
    onDismiss: () -> Unit,
) {
    val persisted by viewModel.watchActions.collectAsStateWithLifecycle()
    val combineShare by viewModel.combineShare.collectAsStateWithLifecycle()
    val iconOnly by viewModel.iconOnlyActions.collectAsStateWithLifecycle()
    var actions by remember(persisted) { mutableStateOf(persisted) }
    val haptic = LocalHapticFeedback.current
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val isDefault =
        actions.all { it.visible } &&
            actions.map { it.action } == WatchActionOrder.DEFAULT.filter { default -> actions.any { it.action == default } }

    fun move(
        from: Int,
        to: Int,
    ) {
        if (from == to || to !in actions.indices) return
        actions = actions.toMutableList().apply { add(to, removeAt(from)) }
        viewModel.setWatchActionOrder(actions.map { it.action })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFlowSheetState(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        FlowSheetHeader(
            title = stringResource(R.string.settings_watch_actions_title),
            subtitle = stringResource(R.string.settings_watch_actions_summary),
            onClose = onDismiss,
            showDragHandle = false,
            actions = {
                TextButton(onClick = viewModel::resetWatchActions, enabled = !isDefault) {
                    Text(stringResource(R.string.reset))
                }
            },
        )
        FlowSwitchRow(
            title = stringResource(R.string.settings_combine_share_title),
            supportingText = stringResource(R.string.settings_combine_share_summary),
            checked = combineShare,
            onCheckedChange = viewModel::setCombineShare,
            leadingIcon = Icons.Outlined.Share,
        )
        FlowSwitchRow(
            title = stringResource(R.string.settings_icon_only_actions_title),
            supportingText = stringResource(R.string.settings_icon_only_actions_summary),
            checked = iconOnly,
            onCheckedChange = viewModel::setIconOnlyActions,
            leadingIcon = Icons.AutoMirrored.Outlined.LabelOff,
        )
        ReorderableColumn(
            list = actions,
            onSettle = ::move,
            onMove = { haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(
                        PaddingValues(
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + SheetBottomSpacing,
                        ),
                    ),
        ) { index, item, isDragging ->
            key(item.action.name) {
                ReorderableItem {
                    Surface(color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = RowPadding)
                                    .semantics {
                                        customActions =
                                            buildList {
                                                if (index > 0) {
                                                    add(
                                                        CustomAccessibilityAction(moveUp) {
                                                            move(index, index - 1)
                                                            true
                                                        },
                                                    )
                                                }
                                                if (index < actions.lastIndex) {
                                                    add(
                                                        CustomAccessibilityAction(moveDown) {
                                                            move(index, index + 1)
                                                            true
                                                        },
                                                    )
                                                }
                                            }
                                    },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (LocalDpadNavigation.current) {
                                FlowReorderButtons(
                                    onMoveUp = if (index > 0) ({ move(index, index - 1) }) else null,
                                    onMoveDown = if (index < actions.lastIndex) ({ move(index, index + 1) }) else null,
                                )
                            } else {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(LocalMinimumInteractiveComponentSize.current)
                                            .draggableHandle(),
                                    contentAlignment = Alignment.Center,
                                ) { ReorderHandle() }
                            }
                            Icon(
                                imageVector = item.action.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = IconSpacing / 2, end = IconSpacing),
                            )
                            Text(
                                text = stringResource(item.action.label),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f).padding(vertical = RowVerticalPadding),
                            )
                            FlowSwitch(
                                checked = item.visible,
                                onCheckedChange = { viewModel.setWatchActionVisible(item.action, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The name a button goes by in settings, the same word the button itself shows at rest. */
@get:StringRes
internal val WatchAction.label: Int
    get() =
        when (this) {
            WatchAction.LIKE_DISLIKE -> R.string.watch_action_like_dislike
            WatchAction.SAVE -> R.string.save
            WatchAction.DOWNLOAD -> R.string.download
            WatchAction.NOTE -> R.string.note_title
            WatchAction.BACKGROUND -> R.string.player_action_background
            WatchAction.SHARE -> R.string.share
            WatchAction.COPY_LINK -> R.string.player_action_copy_link
            WatchAction.COPY_AT_TIME -> R.string.player_action_copy_link_at_time
            WatchAction.REPORT_AI -> R.string.player_action_report_ai
            WatchAction.WATCHED -> R.string.player_action_mark_watched
        }

private val WatchAction.icon: ImageVector
    get() =
        when (this) {
            WatchAction.LIKE_DISLIKE -> Icons.Outlined.ThumbUp
            WatchAction.SAVE -> Icons.Outlined.BookmarkBorder
            WatchAction.DOWNLOAD -> Icons.Outlined.Download
            WatchAction.NOTE -> Icons.Outlined.StickyNote2
            WatchAction.BACKGROUND -> Icons.Outlined.Headphones
            WatchAction.SHARE -> Icons.Outlined.Share
            WatchAction.COPY_LINK -> Icons.Outlined.Link
            WatchAction.COPY_AT_TIME -> Icons.Outlined.Timer
            WatchAction.REPORT_AI -> Icons.Outlined.Flag
            WatchAction.WATCHED -> Icons.Outlined.Visibility
        }
