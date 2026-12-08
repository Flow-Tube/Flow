package io.github.aedev.flow.ui.screens.settings.discord

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SmartButton
import androidx.compose.material.icons.outlined.Title
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.discord.DiscordActivityChoice
import io.github.aedev.flow.discord.DiscordButtonSetting
import io.github.aedev.flow.discord.DiscordCustomization
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsGroupScope
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.choice
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.screens.settings.index.DiscordPresenceIndex

/** One line of the status a template can replace, with the text Flow sends when it is left empty. */
private enum class DiscordTextField(
    val entry: SettingEntry,
    val icon: ImageVector,
    @StringRes val defaultText: Int,
) {
    NAME(DiscordPresenceIndex.name, Icons.Outlined.Badge, R.string.app_name),
    DETAILS(DiscordPresenceIndex.details, Icons.Outlined.Title, R.string.discord_template_default_title),
    STATE(DiscordPresenceIndex.state, Icons.Outlined.Person, R.string.discord_template_default_creator),
    IMAGE_TEXT(DiscordPresenceIndex.imageText, Icons.Outlined.Image, R.string.discord_template_default_title),
    ;

    fun valueIn(custom: DiscordCustomization): String =
        when (this) {
            NAME -> custom.name
            DETAILS -> custom.details
            STATE -> custom.state
            IMAGE_TEXT -> custom.imageText
        }

    fun write(
        custom: DiscordCustomization,
        value: String,
    ): DiscordCustomization =
        when (this) {
            NAME -> custom.copy(name = value)
            DETAILS -> custom.copy(details = value)
            STATE -> custom.copy(state = value)
            IMAGE_TEXT -> custom.copy(imageText = value)
        }
}

@StringRes
private fun activityLabel(choice: DiscordActivityChoice): Int =
    when (choice) {
        DiscordActivityChoice.AUTO -> R.string.discord_activity_auto
        DiscordActivityChoice.LISTENING -> R.string.discord_activity_listening
        DiscordActivityChoice.WATCHING -> R.string.discord_activity_watching
        DiscordActivityChoice.PLAYING -> R.string.discord_activity_playing
        DiscordActivityChoice.COMPETING -> R.string.discord_activity_competing
    }

/** The activity type, the four lines of text and the two link buttons of the Discord status (#2671). */
@Composable
internal fun DiscordCustomizeScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: DiscordCustomizeViewModel = hiltViewModel(),
) {
    val custom by viewModel.customization.collectAsStateWithLifecycle()
    var typeDialog by rememberSaveable { mutableStateOf(false) }
    var textDialog by rememberSaveable { mutableStateOf<DiscordTextField?>(null) }
    var buttonDialog by rememberSaveable { mutableStateOf<Int?>(null) }
    val notSet = stringResource(R.string.discord_button_not_set)

    SettingsPage(
        title = stringResource(R.string.discord_customize_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "discord_presence.type.group") {
            choice(DiscordPresenceIndex.activityType, onClick = { typeDialog = true }, icon = Icons.Outlined.Category) {
                stringResource(activityLabel(custom.activityType))
            }
        }
        group(
            key = "discord_presence.text.group",
            header = R.string.discord_status_text,
            footer = R.string.discord_status_text_footer,
        ) {
            DiscordTextField.entries.forEach { field ->
                nav(field.entry, onClick = { textDialog = field }, showChevron = false, icon = field.icon, valueText = {
                    field.valueIn(custom).ifBlank { stringResource(R.string.discord_template_default, stringResource(field.defaultText)) }
                })
            }
        }
        group(key = "discord_presence.buttons.group", header = R.string.discord_buttons, footer = R.string.discord_buttons_footer) {
            buttonRows(DiscordPresenceIndex.firstButton, custom.button1, notSet, onEdit = { buttonDialog = 1 }) { on ->
                viewModel.update { it.copy(button1 = it.button1.copy(enabled = on)) }
            }
            buttonRows(DiscordPresenceIndex.secondButton, custom.button2, notSet, onEdit = { buttonDialog = 2 }) { on ->
                viewModel.update { it.copy(button2 = it.button2.copy(enabled = on)) }
            }
        }
    }

    if (typeDialog) {
        FlowChoiceDialog(
            title = stringResource(R.string.discord_activity_type),
            options =
                DiscordActivityChoice.entries.map { choice ->
                    val detail = if (choice == DiscordActivityChoice.AUTO) stringResource(R.string.discord_activity_auto_detail) else null
                    FlowChoice(choice, stringResource(activityLabel(choice)), detail)
                },
            selected = custom.activityType,
            onSelect = { choice -> viewModel.update { it.copy(activityType = choice) } },
            onDismiss = { typeDialog = false },
        )
    }
    textDialog?.let { field ->
        DiscordTemplateDialog(
            title = stringResource(field.entry.title),
            initial = field.valueIn(custom),
            placeholder = stringResource(field.defaultText),
            onSave = { value -> viewModel.update { field.write(it, value) } },
            onDismiss = { textDialog = null },
        )
    }
    buttonDialog?.let { index ->
        val current = if (index == 1) custom.button1 else custom.button2
        DiscordButtonDialog(
            title = stringResource(if (index == 1) R.string.discord_button_first else R.string.discord_button_second),
            initial = current,
            onSave = { label, url ->
                viewModel.update {
                    if (index == 1) {
                        it.copy(button1 = it.button1.copy(label = label, url = url))
                    } else {
                        it.copy(button2 = it.button2.copy(label = label, url = url))
                    }
                }
            },
            onDismiss = { buttonDialog = null },
        )
    }
}

private fun SettingsGroupScope.buttonRows(
    entry: SettingEntry,
    setting: DiscordButtonSetting,
    notSet: String,
    onEdit: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
) {
    switch(
        entry,
        checked = setting.enabled,
        onCheckedChange = onEnabledChange,
        summary =
            setting.label.ifBlank {
                notSet
            },
        icon = Icons.Outlined.SmartButton,
    )
    if (setting.enabled) {
        row("${entry.key}.edit") { shape ->
            FlowNavRow(
                title = stringResource(R.string.discord_button_edit),
                supportingText = setting.url.ifBlank { notSet },
                onClick = onEdit,
                showChevron = false,
                leadingIcon = Icons.Outlined.Link,
                shape = shape,
            )
        }
    }
}
