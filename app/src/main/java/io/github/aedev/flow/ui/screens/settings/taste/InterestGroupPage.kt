package io.github.aedev.flow.ui.screens.settings.taste

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow

/**
 * One group of interests with everything in it. Remove forgets a topic, or the whole group, until
 * the viewer watches it again; Block and Boost are the ones Your taste has.
 */
@Composable
internal fun InterestGroupPage(
    state: TasteState,
    groupId: String?,
    onBack: (() -> Unit)?,
    onBoost: (String) -> Unit,
    onBlock: (String) -> Unit,
    onRemove: (List<String>) -> Unit,
) {
    var showing by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val group = remember(state.allGroups, groupId) { interestGroup(state.allGroups, groupId, showing) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    val leave = {
        if (!left) {
            left = true
            onBack?.invoke()
        }
    }
    LaunchedEffect(group, state.loading) {
        when {
            group != null -> showing = group.members.map(TasteTopic::id)
            !state.loading -> leave()
        }
    }

    val title = group?.title() ?: stringResource(R.string.taste_all_interests_title)
    val boost = stringResource(R.string.taste_topic_boost)
    val remove = stringResource(R.string.taste_topic_remove)
    val block = stringResource(R.string.taste_topic_block)
    SettingsPage(title = title, onBack = onBack) {
        if (group == null) return@SettingsPage
        group(key = "interest.topics", header = R.string.taste_group_topics_header) {
            group.members.forEach { topic ->
                row("interest.topic.${topic.id}") { shape ->
                    TasteMenuRow(
                        title = topic.label,
                        value = topic.share,
                        shape = shape,
                        detail = stringResource(evidenceLabel(topic.evidence)),
                        options =
                            listOf(
                                boost to { onBoost(topic.id) },
                                remove to { onRemove(listOf(topic.id) + topic.standsFor) },
                                block to { onBlock(topic.id) },
                            ),
                    )
                }
            }
        }
        group(key = "interest.actions", footer = R.string.taste_group_footer) {
            row("interest.remove_group") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.taste_group_remove),
                    onClick = { confirmRemove = true },
                    shape = shape,
                    leadingIcon = Icons.Outlined.Delete,
                    showChevron = false,
                    destructive = true,
                )
            }
        }
    }

    if (confirmRemove && group != null) {
        val count = group.members.size
        FlowAlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.taste_group_remove_title)) },
            text = { Text(pluralStringResource(R.plurals.taste_group_remove_body, count, count)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemove = false
                        onRemove(group.keys)
                        leave()
                    },
                ) { Text(stringResource(R.string.taste_topic_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
