package io.github.aedev.flow.ui.components.videoplayer.info

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.platform.ShareTargetChosenReceiver
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSheetHeader
import io.github.aedev.flow.ui.components.shared.FlowSwitch
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionRow
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsGroup
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsSheet
import io.github.aedev.flow.ui.components.shared.rememberShareLinksWithoutText
import io.github.aedev.flow.utils.copyLinkToClipboard
import io.github.aedev.flow.utils.formatDuration
import io.github.aedev.flow.utils.shareVideoIntent
import io.github.aedev.flow.utils.videoSendIntent
import io.github.aedev.flow.utils.youtubeShortsUrl
import io.github.aedev.flow.utils.youtubeWatchUrl

private val StartAtSpacing = 8.dp

/** The video a share sheet shares. [startSeconds] is where it is playing, or null when a start time makes no sense. */
internal class ShareSubject(
    val videoId: String,
    val title: String,
    val isShort: Boolean,
    val startSeconds: Long?,
    val isLive: Boolean = false,
)

/**
 * What the one Share button opens: a start time, the apps shared to recently, Copy link, and the
 * system share sheet for everything else, and Open in another player, which hands the video to an
 * app on this phone through [onOpenInPlayer]. The system sheet tells Flow which app was picked, which is
 * how the recent apps are learned; nothing here guesses at apps.
 */
@Composable
internal fun VideoShareSheet(
    subject: ShareSubject,
    onOpenInPlayer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val linkOnly by rememberShareLinksWithoutText()
    val targets by rememberRecentShareTargets()
    var atTime by rememberSaveable(subject.videoId) { mutableStateOf(false) }
    val start = subject.startSeconds?.takeIf { atTime }

    QuickActionsSheet(onDismiss = onDismiss) { sheet ->
        FlowSheetHeader(
            title = stringResource(R.string.share),
            onClose = sheet::close,
            showDragHandle = false,
            dividerAlpha = null,
            actions = {
                subject.startSeconds?.let { seconds ->
                    StartAtToggle(seconds = seconds, checked = atTime, onCheckedChange = { atTime = it })
                }
            },
        )
        if (targets.isNotEmpty()) {
            RecentShareTargetRow(targets) { target ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                sheet.hideThen {
                    val send = videoSendIntent(context, subject.videoId, subject.title, linkOnly, subject.isShort, start)
                    sendTo(context, send.setComponent(target.component), subject, linkOnly, start)
                    onDismiss()
                }
            }
        }
        QuickActionsGroup(
            title = null,
            rows =
                listOf(
                    QuickActionRow("copy_link") { shape ->
                        FlowNavRow(
                            title = stringResource(R.string.player_action_copy_link),
                            leadingIcon = Icons.Outlined.Link,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                copyLink(context, subject, start)
                                sheet.close()
                            },
                            showChevron = false,
                            shape = shape,
                        )
                    },
                    QuickActionRow("open_in_player") { shape ->
                        FlowNavRow(
                            title = stringResource(R.string.open_in_external_player),
                            leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                            onClick = {
                                sheet.hideThen {
                                    onOpenInPlayer()
                                    onDismiss()
                                }
                            },
                            showChevron = false,
                            shape = shape,
                        )
                    },
                    QuickActionRow("more_apps") { shape ->
                        FlowNavRow(
                            title = stringResource(R.string.share_more_apps),
                            leadingIcon = Icons.Outlined.Apps,
                            onClick = {
                                sheet.hideThen {
                                    openChooser(context, subject, linkOnly, start)
                                    onDismiss()
                                }
                            },
                            showChevron = false,
                            shape = shape,
                        )
                    },
                ),
        )
    }
}

@Composable
private fun StartAtToggle(
    seconds: Long,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = StartAtSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.share_start_at, formatDuration(seconds.toInt())),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(StartAtSpacing))
        FlowSwitch(checked = checked, onCheckedChange = null)
    }
}

private fun copyLink(
    context: Context,
    subject: ShareSubject,
    start: Long?,
) {
    val url = if (subject.isShort) youtubeShortsUrl(subject.videoId) else youtubeWatchUrl(subject.videoId, start)
    copyLinkToClipboard(context, url, if (start != null) R.string.link_with_timestamp_copied else R.string.link_copied)
}

private fun openChooser(
    context: Context,
    subject: ShareSubject,
    linkOnly: Boolean,
    start: Long?,
) {
    context.startActivity(
        shareVideoIntent(
            context,
            subject.videoId,
            subject.title,
            linkOnly,
            subject.isShort,
            start,
            onChosen = ShareTargetChosenReceiver.callback(context),
        ),
    )
}

/** Sends straight to an app picked before; if it can no longer take the share, the system sheet opens instead. */
private fun sendTo(
    context: Context,
    send: Intent,
    subject: ShareSubject,
    linkOnly: Boolean,
    start: Long?,
) {
    try {
        context.startActivity(send)
        send.component?.let { ShareTargetChosenReceiver.record(context, it) }
    } catch (_: ActivityNotFoundException) {
        openChooser(context, subject, linkOnly, start)
    } catch (_: SecurityException) {
        openChooser(context, subject, linkOnly, start)
    }
}
