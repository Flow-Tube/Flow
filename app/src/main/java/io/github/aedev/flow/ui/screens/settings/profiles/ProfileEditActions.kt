package io.github.aedev.flow.ui.screens.settings.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R

private val ButtonSpacing = 8.dp

/** Whether the profile being edited can be deleted from its page, and why not. */
internal enum class ProfileDeletion {
    NEW,
    ALLOWED,
    RUNNING,
    MAIN,
}

internal fun profileDeletion(
    profileId: String?,
    runningId: String,
    defaultId: String?,
): ProfileDeletion =
    when (profileId) {
        null -> ProfileDeletion.NEW
        defaultId -> ProfileDeletion.MAIN
        runningId -> ProfileDeletion.RUNNING
        else -> ProfileDeletion.ALLOWED
    }

/** Create or save at the bottom of the profile editor, and for a profile that may go, a way to delete it. */
@Composable
internal fun ProfileEditActions(
    deletion: ProfileDeletion,
    name: String,
    canSave: Boolean,
    busy: Boolean,
    onCreate: (andSwitch: Boolean) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onAddToHome: (() -> Unit)? = null,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(ButtonSpacing)) {
        if (deletion == ProfileDeletion.NEW) {
            Button(onClick = { onCreate(true) }, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.profiles_create_and_switch))
            }
            FilledTonalButton(onClick = { onCreate(false) }, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.profiles_create))
            }
        } else {
            Button(onClick = onSave, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.profiles_save))
            }
            if (onAddToHome != null) {
                FilledTonalButton(onClick = onAddToHome, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        Icons.AutoMirrored.Outlined.AddToHomeScreen,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.profiles_add_to_home))
                }
            }
        }
        when (deletion) {
            ProfileDeletion.ALLOWED -> {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    enabled = !busy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.profiles_delete_profile))
                }
            }

            ProfileDeletion.RUNNING, ProfileDeletion.MAIN -> {
                Text(
                    text =
                        stringResource(
                            if (deletion == ProfileDeletion.RUNNING) R.string.profiles_delete_running else R.string.profiles_delete_main,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ProfileDeletion.NEW -> {
                Unit
            }
        }
    }
    if (confirmDelete) {
        DeleteProfileDialog(name = name, onConfirm = onDelete, onDismiss = { confirmDelete = false })
    }
}
