package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object RamBufferIndex {
    private val page = SettingsDestination.RAM_BUFFER

    val enabled =
        SettingEntry(
            key = "ram_buffer.enabled",
            title = R.string.ram_buffer_enabled,
            summary = R.string.ram_buffer_enabled_summary,
            destination = page,
        )

    val forwardSection = section("forward", R.string.ram_buffer_section_forward)
    val refillSection = section("refill", R.string.ram_buffer_section_refill)
    val backwardSection = section("backward", R.string.ram_buffer_section_backward)
    val donationSection = section("donation", R.string.ram_buffer_section_donation)
    val memorySection = section("memory", R.string.ram_buffer_section_memory)
    val diskSection = section("disk", R.string.ram_buffer_section_disk)
    val monitorSection = section("monitor", R.string.ram_buffer_section_monitor, R.string.ram_buffer_section_monitor_summary)

    val forwardEnabled =
        inside(forwardSection, "forward_enabled", R.string.ram_buffer_forward_enabled, R.string.ram_buffer_forward_enabled_summary)
    val forwardTarget =
        inside(forwardSection, "forward_target", R.string.ram_buffer_forward_target, R.string.ram_buffer_forward_target_summary)
    val forwardCurrent = inside(forwardSection, "forward_current", R.string.ram_buffer_forward_current)

    val refillEnabled =
        inside(refillSection, "refill_enabled", R.string.ram_buffer_refill_enabled, R.string.ram_buffer_refill_enabled_summary)
    val refillThreshold =
        inside(refillSection, "refill_threshold", R.string.ram_buffer_refill_threshold, R.string.ram_buffer_refill_threshold_summary)
    val refillStatus = inside(refillSection, "refill_status", R.string.ram_buffer_refill_status)

    val backwardEnabled =
        inside(backwardSection, "backward_enabled", R.string.ram_buffer_backward_enabled, R.string.ram_buffer_backward_enabled_summary)
    val backwardMode =
        inside(backwardSection, "backward_mode", R.string.ram_buffer_backward_mode, R.string.ram_buffer_backward_mode_summary)
    val fixedBackward =
        inside(backwardSection, "fixed_backward", R.string.ram_buffer_fixed_backward, R.string.ram_buffer_fixed_backward_summary)
    val backwardCurrent = inside(backwardSection, "backward_current", R.string.ram_buffer_backward_current)

    val donation = inside(donationSection, "donation", R.string.ram_buffer_donation, R.string.ram_buffer_donation_summary)
    val strategy = inside(donationSection, "strategy", R.string.ram_buffer_strategy, R.string.ram_buffer_strategy_summary)
    val reclaimUnderPressure =
        inside(donationSection, "reclaim_pressure", R.string.ram_buffer_reclaim_pressure, R.string.ram_buffer_reclaim_pressure_summary)

    val ramManagement =
        inside(memorySection, "ram_management", R.string.ram_buffer_ram_management, R.string.ram_buffer_ram_management_summary)
    val useSuggestedTarget = inside(memorySection, "use_suggested", R.string.ram_buffer_use_suggested)
    val allocatorTarget =
        inside(memorySection, "allocator_target", R.string.ram_buffer_allocator_target, R.string.ram_buffer_allocator_target_summary)
    val allocatorCurrent = inside(memorySection, "allocator_current", R.string.ram_buffer_allocator_current)
    val memoryPressure = inside(memorySection, "memory_pressure", R.string.ram_buffer_memory_pressure)

    val diskStatus = inside(diskSection, "disk_status", R.string.ram_buffer_disk_status)

    val apply =
        SettingEntry(
            key = "ram_buffer.apply",
            title = R.string.ram_buffer_apply,
            summary = R.string.ram_buffer_apply_summary,
            destination = page,
        )
    val restoreDefaults =
        SettingEntry(
            key = "ram_buffer.restore",
            title = R.string.ram_buffer_restore_defaults,
            summary = R.string.ram_buffer_restore_defaults_summary,
            destination = page,
        )

    val sections = listOf(forwardSection, refillSection, backwardSection, donationSection, memorySection, diskSection, monitorSection)

    val all =
        listOf(enabled) + sections +
            listOf(
                forwardEnabled,
                forwardTarget,
                refillEnabled,
                refillThreshold,
                backwardEnabled,
                backwardMode,
                fixedBackward,
                donation,
                strategy,
                reclaimUnderPressure,
                ramManagement,
                useSuggestedTarget,
                allocatorTarget,
                diskStatus,
                apply,
                restoreDefaults,
            )

    private fun section(
        id: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(key = "ram_buffer.section.$id", title = title, summary = summary, destination = page)

    // A row inside a collapsed section is found through its section row, which opens it.
    private fun inside(
        section: SettingEntry,
        id: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(key = "ram_buffer.$id", title = title, summary = summary, destination = page, revealVia = section.key)
}
