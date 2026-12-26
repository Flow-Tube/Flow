package io.github.aedev.flow.ui.components.profiles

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

/** A video menu's page of the [profiles] that aren't in use; picking one switches to it and plays the video there. */
@Composable
internal fun OtherProfilesPage(
    profiles: List<Profile>,
    onPlay: (Profile) -> Unit,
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
                    FlowNavRow(
                        title = profile.displayName(context),
                        supportingText = stringResource(R.string.profiles_switch_and_play),
                        onClick = { onPlay(profile) },
                        showChevron = false,
                        leadingContent = { ProfileAvatar(profile) },
                        shape = shape,
                    )
                }
            },
    )
}
