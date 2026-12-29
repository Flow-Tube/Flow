package io.github.aedev.flow.ui.screens.settings.notifications

import android.content.Intent
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.R
import io.github.aedev.flow.notification.BackgroundWorkPolicy
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.choice
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.screens.settings.index.NotificationsIndex

/** The background feed check, which kinds of alert Flow may post, and the system channel settings. */
@Composable
internal fun NotificationSettingsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: NotificationSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val newVideosOn by viewModel.newVideos.collectAsStateWithLifecycle()
    val interval by viewModel.intervalMinutes.collectAsStateWithLifecycle()
    val backgroundAllowed by viewModel.backgroundAllowed.collectAsStateWithLifecycle()
    var showIntervalDialog by rememberSaveable { mutableStateOf(false) }
    var showInboxDialog by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshBackgroundWork()
        onPauseOrDispose { }
    }

    val intervalLabel = subscriptionCheckIntervalLabel(interval)
    val intervalSummary =
        when {
            !enabled -> stringResource(R.string.notif_check_interval_disabled)
            !newVideosOn -> stringResource(R.string.notif_check_interval_off_new_videos)
            else -> stringResource(R.string.notif_check_interval_subtitle_template, intervalLabel)
        }
    val restrictedTitle = stringResource(R.string.notif_background_restricted_title)
    val restrictedBody = stringResource(R.string.notif_background_restricted_subtitle)

    SettingsPage(
        title = stringResource(R.string.notif_settings_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "notifications.schedule", header = R.string.notif_check_interval_section_header) {
            switch(
                NotificationsIndex.enabled,
                enabled,
                { on ->
                    viewModel.setEnabled(on)
                    if (on && !backgroundAllowed) BackgroundWorkPolicy.requestUnrestrictedBackgroundWork(context)
                },
                icon = Icons.Outlined.NotificationsActive,
            )
            if (enabled && !backgroundAllowed) {
                row("notifications.restricted") { shape ->
                    FlowNavRow(
                        title = restrictedTitle,
                        supportingText = restrictedBody,
                        leadingIcon = Icons.Outlined.BatteryAlert,
                        showChevron = false,
                        shape = shape,
                        onClick = { BackgroundWorkPolicy.requestUnrestrictedBackgroundWork(context) },
                    )
                }
            }
            nav(
                NotificationsIndex.interval,
                value = intervalSummary,
                enabled = enabled && newVideosOn,
                showChevron = false,
                icon = Icons.Outlined.Schedule,
                onClick = { showIntervalDialog = true },
            )
        }
        group(key = "notifications.types", header = R.string.settings_section_notification_types) {
            switch(
                NotificationsIndex.newVideos,
                viewModel.newVideos,
                viewModel::setNewVideos,
                enabled = enabled,
                icon = Icons.Outlined.Subscriptions,
            )
            choice(NotificationsIndex.inbox, onClick = { showInboxDialog = true }, icon = Icons.Outlined.Inbox) {
                val source by viewModel.inboxSource.collectAsStateWithLifecycle()
                inboxSourceLabel(source)
            }
            switch(
                NotificationsIndex.shorts,
                viewModel.shorts,
                viewModel::setShorts,
                enabled = enabled && newVideosOn,
                icon = Icons.Outlined.Slideshow,
            )
            switch(
                NotificationsIndex.scheduled,
                viewModel.scheduled,
                viewModel::setScheduled,
                enabled = enabled && newVideosOn,
                icon = Icons.Outlined.Event,
            )
            switch(
                NotificationsIndex.downloads,
                viewModel.downloads,
                viewModel::setDownloads,
                enabled = enabled,
                icon = Icons.Outlined.Download,
            )
            switch(
                NotificationsIndex.reminders,
                viewModel.reminders,
                viewModel::setReminders,
                enabled = enabled,
                icon = Icons.Outlined.Bedtime,
            )
            if (BuildConfig.UPDATER_ENABLED) {
                switch(
                    NotificationsIndex.updates,
                    viewModel.updates,
                    viewModel::setUpdates,
                    enabled = enabled,
                    icon = Icons.Outlined.Update,
                )
                switch(
                    NotificationsIndex.updatePageOnLaunch,
                    viewModel.updatePageOnLaunch,
                    viewModel::setUpdatePageOnLaunch,
                    icon = Icons.Outlined.NewReleases,
                )
            }
            switch(
                NotificationsIndex.general,
                viewModel.general,
                viewModel::setGeneral,
                enabled = enabled,
                icon = Icons.Outlined.Notifications,
            )
        }
        group(key = "notifications.system", header = R.string.settings_section_more) {
            nav(
                NotificationsIndex.system,
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                showChevron = false,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
            )
        }
    }

    if (showIntervalDialog) {
        SubscriptionCheckIntervalDialog(
            selected = interval,
            onSelect = viewModel::setInterval,
            onDismiss = { showIntervalDialog = false },
        )
    }
    if (showInboxDialog) {
        val source by viewModel.inboxSource.collectAsStateWithLifecycle()
        InboxSourceDialog(
            selected = source,
            onSelect = viewModel::setInboxSource,
            onDismiss = { showInboxDialog = false },
        )
    }
}
