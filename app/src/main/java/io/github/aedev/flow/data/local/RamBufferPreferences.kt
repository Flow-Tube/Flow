package io.github.aedev.flow.data.local

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.player.buffer.BackBufferMode
import io.github.aedev.flow.player.buffer.MemoryStrategy
import io.github.aedev.flow.player.buffer.RamBufferConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The video player's opt-in RAM buffer settings, kept with the other buffer settings in the device store. */
@Singleton
class RamBufferPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val config: Flow<RamBufferConfig> =
            context.devicePreferencesDataStore.data
                .map { it.toConfig() }
                .distinctUntilChanged()

        /** Stores [config] as given after [RamBufferConfig.sanitized]; no value is kept out of range. */
        suspend fun save(config: RamBufferConfig) {
            context.devicePreferencesDataStore.edit { it.write(config.sanitized()) }
        }

        private fun Preferences.toConfig(): RamBufferConfig {
            val defaults = RamBufferConfig.DEFAULT
            return RamBufferConfig(
                enabled = this[ENABLED] ?: defaults.enabled,
                forwardEnabled = this[FORWARD_ENABLED] ?: defaults.forwardEnabled,
                forwardTargetSec = this[FORWARD_TARGET_SEC] ?: defaults.forwardTargetSec,
                refillEnabled = this[REFILL_ENABLED] ?: defaults.refillEnabled,
                refillThresholdSec = this[REFILL_THRESHOLD_SEC] ?: defaults.refillThresholdSec,
                backwardEnabled = this[BACKWARD_ENABLED] ?: defaults.backwardEnabled,
                backwardMode = enumOrNull<BackBufferMode>(this[BACKWARD_MODE]) ?: defaults.backwardMode,
                fixedBackwardSec = this[FIXED_BACKWARD_SEC] ?: defaults.fixedBackwardSec,
                donationEnabled = this[DONATION_ENABLED] ?: defaults.donationEnabled,
                strategy = enumOrNull<MemoryStrategy>(this[STRATEGY]) ?: defaults.strategy,
                reclaimUnderPressure = this[RECLAIM_UNDER_PRESSURE] ?: defaults.reclaimUnderPressure,
                ramManagementEnabled = this[RAM_MANAGEMENT_ENABLED] ?: defaults.ramManagementEnabled,
                useSuggestedTarget = this[USE_SUGGESTED_TARGET] ?: defaults.useSuggestedTarget,
                allocatorTargetMb = this[ALLOCATOR_TARGET_MB] ?: defaults.allocatorTargetMb,
            ).sanitized()
        }

        private fun MutablePreferences.write(config: RamBufferConfig) {
            this[ENABLED] = config.enabled
            this[FORWARD_ENABLED] = config.forwardEnabled
            this[FORWARD_TARGET_SEC] = config.forwardTargetSec
            this[REFILL_ENABLED] = config.refillEnabled
            this[REFILL_THRESHOLD_SEC] = config.refillThresholdSec
            this[BACKWARD_ENABLED] = config.backwardEnabled
            this[BACKWARD_MODE] = config.backwardMode.name
            this[FIXED_BACKWARD_SEC] = config.fixedBackwardSec
            this[DONATION_ENABLED] = config.donationEnabled
            this[STRATEGY] = config.strategy.name
            this[RECLAIM_UNDER_PRESSURE] = config.reclaimUnderPressure
            this[RAM_MANAGEMENT_ENABLED] = config.ramManagementEnabled
            this[USE_SUGGESTED_TARGET] = config.useSuggestedTarget
            this[ALLOCATOR_TARGET_MB] = config.allocatorTargetMb
        }

        private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? = enumValues<T>().firstOrNull { it.name == name }

        private companion object {
            val ENABLED = booleanPreferencesKey("ram_buffer_enabled")
            val FORWARD_ENABLED = booleanPreferencesKey("ram_buffer_forward_enabled")
            val FORWARD_TARGET_SEC = intPreferencesKey("ram_buffer_forward_target_sec")
            val REFILL_ENABLED = booleanPreferencesKey("ram_buffer_refill_enabled")
            val REFILL_THRESHOLD_SEC = intPreferencesKey("ram_buffer_refill_threshold_sec")
            val BACKWARD_ENABLED = booleanPreferencesKey("ram_buffer_backward_enabled")
            val BACKWARD_MODE = stringPreferencesKey("ram_buffer_backward_mode")
            val FIXED_BACKWARD_SEC = intPreferencesKey("ram_buffer_fixed_backward_sec")
            val DONATION_ENABLED = booleanPreferencesKey("ram_buffer_donation_enabled")
            val STRATEGY = stringPreferencesKey("ram_buffer_memory_strategy")
            val RECLAIM_UNDER_PRESSURE = booleanPreferencesKey("ram_buffer_reclaim_under_pressure")
            val RAM_MANAGEMENT_ENABLED = booleanPreferencesKey("ram_buffer_ram_management_enabled")
            val USE_SUGGESTED_TARGET = booleanPreferencesKey("ram_buffer_use_suggested_target")
            val ALLOCATOR_TARGET_MB = intPreferencesKey("ram_buffer_allocator_target_mb")
        }
    }
