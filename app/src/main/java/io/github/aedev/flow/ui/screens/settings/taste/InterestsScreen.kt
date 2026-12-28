package io.github.aedev.flow.ui.screens.settings.taste

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowNavRow

private val LoadingHeight = 240.dp
private const val LIST_PAGE = "list"

/**
 * Every group of interests Flow learned, and with [groupRef] one of them opened: all its topics,
 * each to boost, remove or block. Your taste lists the strongest groups only.
 */
@Composable
internal fun InterestsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    groupRef: String?,
    onNavigate: (SettingsTarget) -> Unit,
    viewModel: TasteViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The list and an opened group are one settings page; each keeps its own scroll.
    val pages = rememberSaveableStateHolder()
    pages.SaveableStateProvider(groupRef ?: LIST_PAGE) {
        if (groupRef == null) {
            InterestList(state, onBack, highlight) { group ->
                onNavigate(SettingsTarget(SettingsDestination.INTERESTS, tab = InterestGroupRef.encode(group.id)))
            }
        } else {
            InterestGroupPage(
                state = state,
                groupId = InterestGroupRef.decode(groupRef),
                onBack = onBack,
                onBoost = { viewModel.setTopicPreferred(it, true) },
                onBlock = viewModel::blockTopic,
                onRemove = viewModel::forgetTopics,
            )
        }
    }
}

@Composable
private fun InterestList(
    state: TasteState,
    onBack: (() -> Unit)?,
    highlight: String?,
    onOpen: (TasteGroup) -> Unit,
) {
    SettingsPage(title = stringResource(R.string.taste_all_interests_title), onBack = onBack, highlight = highlight) {
        when {
            state.loading -> {
                item("interests.loading") { FlowLoadingIndicator(Modifier.fillMaxWidth().height(LoadingHeight)) }
            }

            state.rebuilding -> {
                item("interests.rebuilding") { TasteNote(stringResource(R.string.taste_interests_rebuilding)) }
            }

            state.allGroups.isEmpty() -> {
                item("interests.empty") {
                    FlowEmptyState(
                        title = stringResource(R.string.taste_all_interests_empty_title),
                        subtitle = stringResource(R.string.taste_interests_empty),
                        icon = Icons.Outlined.Category,
                    )
                }
            }

            else -> {
                group(key = "interests.groups", footer = R.string.taste_all_interests_footer) {
                    state.allGroups.forEach { group ->
                        row("interests.group.${group.id}") { shape -> InterestGroupRow(group, shape) { onOpen(group) } }
                    }
                }
            }
        }
    }
}

/** A group as a row that opens it: its name, its weight beside the strongest group, and how much is in it. */
@Composable
private fun InterestGroupRow(
    group: TasteGroup,
    shape: Shape,
    onClick: () -> Unit,
) {
    val count = group.members.size
    val detail =
        pluralStringResource(R.plurals.taste_group_topics, count, count) + " · " + stringResource(evidenceLabel(group.evidence))
    FlowNavRow(
        title = group.title(),
        onClick = onClick,
        shape = shape,
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(MeterSpacing)) {
                LinearProgressIndicator(progress = { group.share.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}
