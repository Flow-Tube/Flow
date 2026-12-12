package io.github.aedev.flow.ui.screens.settings.playback

import androidx.annotation.OptIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.aedev.flow.R
import io.github.aedev.flow.player.buffer.BackBufferMode
import io.github.aedev.flow.player.buffer.MemoryStrategy
import io.github.aedev.flow.player.buffer.RamBufferConfig
import io.github.aedev.flow.player.buffer.RamBufferIssue
import io.github.aedev.flow.player.buffer.RamBufferSnapshot
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsGroupScope
import io.github.aedev.flow.ui.components.settings.SettingsListScope
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.info
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.notice
import io.github.aedev.flow.ui.components.settings.slider
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.settings.toggleGroup
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.screens.settings.index.RamBufferIndex
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private const val FORWARD_STEP_SEC = 10
private const val REFILL_STEP_SEC = 5
private const val BACKWARD_STEP_SEC = 5
private const val ALLOCATOR_STEP_MB = 16

/**
 * Buffering & RAM cache: the opt-in RAM sliding buffer of the video player, one collapsible section
 * per part of it, and a live view of what the running player holds.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun RamBufferSettingsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: RamBufferSettingsViewModel = hiltViewModel(),
) {
    val config by viewModel.edited.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle()
    val issues by viewModel.issues.collectAsStateWithLifecycle()
    val playerActive by viewModel.playerActive.collectAsStateWithLifecycle()
    var expanded by rememberSaveable {
        mutableStateOf(listOfNotNull(highlight?.takeIf { key -> RamBufferIndex.sections.any { it.key == key } }))
    }
    val toggle: (SettingEntry) -> Unit = { entry -> expanded = if (entry.key in expanded) expanded - entry.key else expanded + entry.key }
    val modeOptions =
        listOf(
            FlowToggleOption(BackBufferMode.DYNAMIC, stringResource(R.string.ram_buffer_mode_dynamic)),
            FlowToggleOption(BackBufferMode.FIXED, stringResource(R.string.ram_buffer_mode_fixed)),
        )
    val strategyOptions =
        listOf(
            FlowToggleOption(MemoryStrategy.PRIORITIZE_BACKWARD, stringResource(R.string.ram_buffer_strategy_backward)),
            FlowToggleOption(MemoryStrategy.BALANCED, stringResource(R.string.ram_buffer_strategy_balanced)),
            FlowToggleOption(MemoryStrategy.PRIORITIZE_FORWARD, stringResource(R.string.ram_buffer_strategy_forward)),
        )
    val diskStatus =
        stringResource(
            if (saved.enabled &&
                playerActive
            ) {
                R.string.ram_buffer_disk_disabled
            } else {
                R.string.ram_buffer_disk_in_use
            },
        )
    val heap = viewModel.heap
    val suggested = stringResource(R.string.ram_buffer_megabytes, heap.suggestedMb)
    val heapLimit = stringResource(R.string.ram_buffer_megabytes, heap.heapLimitMb)
    val ceiling = stringResource(R.string.ram_buffer_megabytes, heap.ceilingMb)
    val suggestedSummary = stringResource(R.string.ram_buffer_use_suggested_summary, suggested, heapLimit)

    SettingsPage(title = stringResource(R.string.ram_buffer_title), onBack = onBack, highlight = highlight) {
        group(key = "ram_buffer.master", footer = R.string.ram_buffer_master_footer) {
            switch(RamBufferIndex.enabled, checked = config.enabled, onCheckedChange = { on -> viewModel.edit { copy(enabled = on) } })
        }
        if (saved.enabled != playerActive) {
            notice(
                key = "ram_buffer.pending_restart",
                text = { stringResource(if (saved.enabled) R.string.ram_buffer_pending_on else R.string.ram_buffer_pending_off) },
            )
        }
        issuesNotices(issues, suggested, heapLimit, ceiling)
        if (hasChanges) notice(key = "ram_buffer.unsaved", text = { stringResource(R.string.ram_buffer_unsaved) }, isWarning = true)

        section(RamBufferIndex.forwardSection, RamBufferIndex.forwardSection.key in expanded, toggle) {
            switch(RamBufferIndex.forwardEnabled, checked = config.forwardEnabled, onCheckedChange = { on: Boolean ->
                viewModel.edit { copy(forwardEnabled = on) }
            })
            secondsSlider(
                RamBufferIndex.forwardTarget,
                config.forwardTargetSec,
                RamBufferConfig.FORWARD_TARGET_RANGE_SEC,
                FORWARD_STEP_SEC,
                config.forwardEnabled,
            ) {
                viewModel.edit { copy(forwardTargetSec = it) }
            }
            liveRow(RamBufferIndex.forwardCurrent, viewModel.monitor) { secondsText(it.forwardUs) }
        }
        section(RamBufferIndex.refillSection, RamBufferIndex.refillSection.key in expanded, toggle) {
            switch(RamBufferIndex.refillEnabled, checked = config.refillEnabled, onCheckedChange = { on: Boolean ->
                viewModel.edit { copy(refillEnabled = on) }
            })
            secondsSlider(
                RamBufferIndex.refillThreshold,
                config.refillThresholdSec,
                RamBufferConfig.REFILL_THRESHOLD_RANGE_SEC,
                REFILL_STEP_SEC,
                config.refillEnabled && config.forwardEnabled,
            ) { viewModel.edit { copy(refillThresholdSec = it) } }
            liveRow(RamBufferIndex.refillStatus, viewModel.monitor) { refillText(it) }
        }
        section(RamBufferIndex.backwardSection, RamBufferIndex.backwardSection.key in expanded, toggle) {
            switch(RamBufferIndex.backwardEnabled, checked = config.backwardEnabled, onCheckedChange = { on: Boolean ->
                viewModel.edit { copy(backwardEnabled = on) }
            })
            toggleGroup(
                RamBufferIndex.backwardMode,
                modeOptions,
                config.backwardMode,
                { mode -> viewModel.edit { copy(backwardMode = mode) } },
                enabled = config.backwardEnabled,
            )
            secondsSlider(
                RamBufferIndex.fixedBackward,
                config.fixedBackwardSec,
                RamBufferConfig.FIXED_BACKWARD_RANGE_SEC,
                BACKWARD_STEP_SEC,
                config.backwardEnabled && config.backwardMode == BackBufferMode.FIXED,
            ) { viewModel.edit { copy(fixedBackwardSec = it) } }
            liveRow(RamBufferIndex.backwardCurrent, viewModel.monitor) { secondsText(it.backwardUs) }
        }
        section(RamBufferIndex.donationSection, RamBufferIndex.donationSection.key in expanded, toggle) {
            switch(RamBufferIndex.donation, checked = config.donationEnabled, onCheckedChange = { on: Boolean ->
                viewModel.edit { copy(donationEnabled = on) }
            })
            toggleGroup(
                RamBufferIndex.strategy,
                strategyOptions,
                config.strategy,
                { strategy -> viewModel.edit { copy(strategy = strategy) } },
                enabled = config.donationEnabled && config.ramManagementEnabled,
            )
            switch(
                RamBufferIndex.reclaimUnderPressure,
                checked = config.reclaimUnderPressure,
                onCheckedChange = { on: Boolean -> viewModel.edit { copy(reclaimUnderPressure = on) } },
                enabled = config.ramManagementEnabled,
            )
        }
        section(RamBufferIndex.memorySection, RamBufferIndex.memorySection.key in expanded, toggle) {
            switch(RamBufferIndex.ramManagement, checked = config.ramManagementEnabled, onCheckedChange = { on: Boolean ->
                viewModel.edit { copy(ramManagementEnabled = on) }
            })
            switch(
                RamBufferIndex.useSuggestedTarget,
                checked = config.useSuggestedTarget,
                onCheckedChange = { on: Boolean -> viewModel.edit { copy(useSuggestedTarget = on) } },
                enabled = config.ramManagementEnabled,
                summary = suggestedSummary,
            )
            slider(
                entry = RamBufferIndex.allocatorTarget,
                value = (if (config.useSuggestedTarget) heap.suggestedMb else config.allocatorTargetMb).toFloat(),
                onValueCommitted = { mb ->
                    val rounded = (mb / ALLOCATOR_STEP_MB).roundToInt() * ALLOCATOR_STEP_MB
                    viewModel.edit { copy(allocatorTargetMb = rounded.coerceIn(RamBufferConfig.ALLOCATOR_TARGET_RANGE_MB)) }
                },
                valueRange =
                    RamBufferConfig.ALLOCATOR_TARGET_RANGE_MB.first.toFloat()..RamBufferConfig.ALLOCATOR_TARGET_RANGE_MB.last.toFloat(),
                valueLabel = { stringResource(R.string.ram_buffer_megabytes, it.roundToInt()) },
                enabled = config.ramManagementEnabled && !config.useSuggestedTarget,
            )
            liveRow(RamBufferIndex.allocatorCurrent, viewModel.monitor) {
                stringResource(R.string.settings_value_pair, megabytesText(it.allocatedBytes), megabytesText(it.allocatorTargetBytes))
            }
            liveRow(RamBufferIndex.memoryPressure, viewModel.monitor, requiresPlayer = false) { pressureText(it) }
        }
        section(RamBufferIndex.diskSection, RamBufferIndex.diskSection.key in expanded, toggle, footer = R.string.ram_buffer_disk_scope) {
            info(RamBufferIndex.diskStatus, diskStatus)
        }
        section(
            RamBufferIndex.monitorSection,
            RamBufferIndex.monitorSection.key in expanded,
            toggle,
            footer = R.string.ram_buffer_monitor_footnote,
        ) {
            row("ram_buffer.monitor.timeline") { shape ->
                val snapshot by viewModel.monitor.collectAsStateWithLifecycle()
                RamBufferTimelineRow(snapshot, shape)
            }
            monitorRows(viewModel.monitor, config.donationEnabled)
        }
        group(key = "ram_buffer.actions") {
            nav(RamBufferIndex.apply, onClick = viewModel::apply, enabled = hasChanges, showChevron = false)
            nav(RamBufferIndex.restoreDefaults, onClick = viewModel::restoreDefaults, showChevron = false)
        }
    }
}

private fun SettingsListScope.section(
    entry: SettingEntry,
    expanded: Boolean,
    onToggle: (SettingEntry) -> Unit,
    footer: Int? = null,
    rows: SettingsGroupScope.() -> Unit,
) = group(key = "${entry.key}.group", footer = footer.takeIf { expanded }) {
    nav(
        entry,
        onClick = { onToggle(entry) },
        showChevron = false,
        icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
    )
    if (expanded) rows()
}

private fun SettingsListScope.issuesNotices(
    issues: Set<RamBufferIssue>,
    suggested: String,
    heapLimit: String,
    ceiling: String,
) {
    issues.forEach { issue ->
        notice(key = "ram_buffer.issue.${issue.name}", isWarning = true, text = {
            when (issue) {
                RamBufferIssue.REFILL_TOO_CLOSE_TO_TARGET -> {
                    stringResource(
                        R.string.ram_buffer_issue_refill,
                        RamBufferConfig.MIN_REFILL_GAP_SEC,
                    )
                }

                RamBufferIssue.DYNAMIC_NEEDS_RAM_MANAGEMENT -> {
                    stringResource(R.string.ram_buffer_issue_dynamic)
                }

                RamBufferIssue.ALLOCATOR_ABOVE_SUGGESTED -> {
                    stringResource(R.string.ram_buffer_issue_above_suggested, suggested, heapLimit)
                }

                RamBufferIssue.ALLOCATOR_ABOVE_CEILING -> {
                    stringResource(R.string.ram_buffer_issue_above_ceiling, ceiling)
                }
            }
        })
    }
}

private fun SettingsGroupScope.monitorRows(
    monitor: StateFlow<RamBufferSnapshot?>,
    donationEnabled: Boolean,
) {
    monitorRow("position", R.string.ram_buffer_monitor_position, monitor) { secondsText(it.playbackPositionUs) }
    monitorRow("forward", R.string.ram_buffer_monitor_forward, monitor) { secondsText(it.forwardUs) }
    monitorRow("backward", R.string.ram_buffer_monitor_backward, monitor) { secondsText(it.backwardUs) }
    monitorRow("total", R.string.ram_buffer_monitor_total, monitor) { secondsText(it.retainedUs) }
    monitorRow("target", R.string.ram_buffer_monitor_target, monitor) { megabytesText(it.allocatorTargetBytes) }
    monitorRow("usage", R.string.ram_buffer_monitor_usage, monitor) { megabytesText(it.allocatedBytes) }
    monitorRow("pool", R.string.ram_buffer_monitor_pool, monitor) { megabytesText(it.pooledBytes) }
    monitorRow("released", R.string.ram_buffer_monitor_released, monitor) { megabytesText(it.releasedToPoolBytes) }
    monitorRow("reclaims", R.string.ram_buffer_monitor_reclaims, monitor) { it.reclaimSteps.toString() }
    monitorRow("refill", R.string.ram_buffer_monitor_refill, monitor) { refillText(it) }
    monitorRow("loading", R.string.ram_buffer_monitor_loading, monitor) { loadingText(it) }
    monitorRow("donation", R.string.ram_buffer_monitor_donation, monitor) {
        stringResource(if (donationEnabled) R.string.ram_buffer_state_enabled else R.string.ram_buffer_state_disabled)
    }
    monitorRow("disk", R.string.ram_buffer_monitor_disk, monitor) { stringResource(R.string.ram_buffer_state_disabled) }
    monitorRow("pressure", R.string.ram_buffer_monitor_pressure, monitor, requiresPlayer = false) { pressureText(it) }
}

private fun SettingsGroupScope.secondsSlider(
    entry: SettingEntry,
    valueSec: Int,
    range: IntRange,
    stepSec: Int,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) = slider(
    entry = entry,
    value = valueSec.coerceIn(range).toFloat(),
    onValueCommitted = { committed -> onCommit(((committed / stepSec).roundToInt() * stepSec).coerceIn(range)) },
    valueRange = range.first.toFloat()..range.last.toFloat(),
    steps = (range.last - range.first) / stepSec - 1,
    valueLabel = { stringResource(R.string.settings_seconds_value, it.roundToInt().toString()) },
    enabled = enabled,
)

private fun SettingsGroupScope.liveRow(
    entry: SettingEntry,
    monitor: StateFlow<RamBufferSnapshot?>,
    requiresPlayer: Boolean = true,
    value: @Composable (RamBufferSnapshot) -> String,
) = monitorRow(entry.key, entry.title, monitor, requiresPlayer, keyed = true, value = value)

private fun SettingsGroupScope.monitorRow(
    id: String,
    title: Int,
    monitor: StateFlow<RamBufferSnapshot?>,
    requiresPlayer: Boolean = true,
    keyed: Boolean = false,
    value: @Composable (RamBufferSnapshot) -> String,
) = row(if (keyed) id else "ram_buffer.monitor.$id") { shape ->
    val snapshot by monitor.collectAsStateWithLifecycle()
    val current = snapshot
    val text =
        when {
            current == null -> ""
            requiresPlayer && !current.active -> stringResource(R.string.ram_buffer_inactive)
            else -> value(current)
        }
    RamBufferLiveRow(stringResource(title), text, shape)
}
