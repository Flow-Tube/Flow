package io.github.aedev.flow.ui.screens.settings.notifications

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog

private val IntervalOptions =
    listOf(
        15 to R.string.notif_interval_15m,
        30 to R.string.notif_interval_30m,
        60 to R.string.notif_interval_1h,
        120 to R.string.notif_interval_2h,
        180 to R.string.notif_interval_3h,
        360 to R.string.notif_interval_6h,
        720 to R.string.notif_interval_12h,
        1440 to R.string.notif_interval_24h,
    )

/** How often the subscription check runs, as its picker names it. */
@Composable
internal fun subscriptionCheckIntervalLabel(minutes: Int): String =
    IntervalOptions.firstOrNull { it.first == minutes }?.let { stringResource(it.second) }
        ?: stringResource(R.string.duration_minutes_short, minutes)

/** The picker for the one subscription check interval that alerts and automatic downloads share. */
@Composable
internal fun SubscriptionCheckIntervalDialog(
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowChoiceDialog(
        title = stringResource(R.string.notif_check_interval_dialog_title),
        description = stringResource(R.string.notif_check_interval_dialog_body),
        options = IntervalOptions.map { (minutes, label) -> FlowChoice(minutes, stringResource(label)) },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}
