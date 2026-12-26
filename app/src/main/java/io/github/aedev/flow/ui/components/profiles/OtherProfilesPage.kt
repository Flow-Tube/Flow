package io.github.aedev.flow.ui.components.profiles

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.profile.Profile
import io.github.aedev.flow.data.profile.displayName
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionRow
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsGroup
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsPageHeader

/**
 * A video menu's page of the [profiles] that aren't in use. Picking one switches to it and plays the video there;
 * its Watch Later button saves the video for it instead, which [savedIn] shows, and stays in this profile.
 */
@Composable
internal fun OtherProfilesPage(
    profiles: List<Profile>,
    savedIn: Set<String>,
    onPlay: (Profile) -> Unit,
    onToggleWatchLater: (Profile) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    QuickActionsPageHeader(title = stringResource(R.string.profiles_open_in_another), onBack = onBack, onClose = onClose)
    QuickActionsGroup(
        title = null,
        rows =
            profiles.map { profile ->
                QuickActionRow(profile.id) { shape ->
                    val name = profile.displayName(context)
                    val saved = profile.id in savedIn
                    FlowNavRow(
                        title = name,
                        supportingText =
                            stringResource(
                                if (saved) R.string.profiles_saved_for_later else R.string.profiles_switch_and_play,
                            ),
                        onClick = { onPlay(profile) },
                        showChevron = false,
                        leadingContent = { ProfileAvatar(profile) },
                        trailingContent = {
                            IconToggleButton(checked = saved, onCheckedChange = { onToggleWatchLater(profile) }) {
                                Icon(
                                    imageVector = if (saved) Icons.Filled.WatchLater else Icons.Outlined.WatchLater,
                                    contentDescription = stringResource(R.string.profiles_watch_later_in, name),
                                )
                            }
                        },
                        shape = shape,
                    )
                }
            },
    )
}
