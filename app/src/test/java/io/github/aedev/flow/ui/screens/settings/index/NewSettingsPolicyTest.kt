package io.github.aedev.flow.ui.screens.settings.index

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class NewSettingsPolicyTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-07T15:30:00Z")
    private val buffer =
        SettingEntry(key = "buffer.cache_size", title = R.string.buffer_settings_title, destination = SettingsDestination.BUFFER)
    private val theme = SettingEntry(key = "theme.follow", title = R.string.settings_item_theme, destination = SettingsDestination.THEME)

    @Test
    fun `the first run marks every existing key as always known, so nothing is new`() {
        val recorded = NewSettingsPolicy.record(null, listOf(buffer.key, theme.key), now, zone)

        assertThat(recorded).containsExactly(buffer.key, NewSettingsPolicy.ALWAYS_KNOWN, theme.key, NewSettingsPolicy.ALWAYS_KNOWN)
        assertThat(NewSettingsPolicy.newKeys(recorded, listOf(buffer, theme), now, zone, hours = 720)).isEmpty()
    }

    @Test
    fun `a key that appears later is stamped now, keeps its time and leaves with the index`() {
        val known = mapOf(theme.key to NewSettingsPolicy.ALWAYS_KNOWN, "gone.key" to 5L)

        val recorded = NewSettingsPolicy.record(known, listOf(buffer.key, theme.key), now, zone)
        assertThat(recorded).containsExactly(buffer.key, now.toEpochMilli(), theme.key, NewSettingsPolicy.ALWAYS_KNOWN)

        assertThat(NewSettingsPolicy.record(recorded, listOf(buffer.key, theme.key), now.plus(Duration.ofDays(3)), zone))
            .isEqualTo(recorded)
    }

    @Test
    fun `a new option marks itself and every page row above it, for the chosen number of hours`() {
        val firstSeen = mapOf(buffer.key to now.toEpochMilli(), theme.key to NewSettingsPolicy.ALWAYS_KNOWN)
        val entries = listOf(buffer, theme)

        assertThat(NewSettingsPolicy.newKeys(firstSeen, entries, now.plus(Duration.ofHours(5)), zone, hours = 6))
            .containsExactly(buffer.key, "dest.playback", "dest.buffer")
        assertThat(NewSettingsPolicy.newKeys(firstSeen, entries, now.plus(Duration.ofHours(6)), zone, hours = 6)).isEmpty()
    }

    @Test
    fun `one day lasts a full 24 hours, even across midnight`() {
        val lateEvening = Instant.parse("2026-12-07T22:50:00Z")
        val firstSeen = mapOf(buffer.key to lateEvening.toEpochMilli())

        assertThat(NewSettingsPolicy.newKeys(firstSeen, listOf(buffer), lateEvening.plus(Duration.ofHours(23)), zone, hours = 24))
            .contains(buffer.key)
        assertThat(NewSettingsPolicy.newKeys(firstSeen, listOf(buffer), lateEvening.plus(Duration.ofHours(24)), zone, hours = 24))
            .isEmpty()
    }

    @Test
    fun `an epoch day from an older build counts from that day's local midnight, and is rewritten as milliseconds`() {
        val day = LocalDate.of(2026, 12, 5)
        val midnight = day.atStartOfDay(zone).toInstant()
        val legacy = mapOf(buffer.key to day.toEpochDay(), theme.key to NewSettingsPolicy.ALWAYS_KNOWN)

        assertThat(NewSettingsPolicy.record(legacy, listOf(buffer.key, theme.key), now, zone))
            .containsExactly(buffer.key, midnight.toEpochMilli(), theme.key, NewSettingsPolicy.ALWAYS_KNOWN)
        assertThat(NewSettingsPolicy.newKeys(legacy, listOf(buffer), midnight.plus(Duration.ofHours(71)), zone, hours = 72))
            .contains(buffer.key)
        assertThat(NewSettingsPolicy.newKeys(legacy, listOf(buffer), midnight.plus(Duration.ofHours(72)), zone, hours = 72))
            .isEmpty()
    }

    @Test
    fun `off, or before Settings was ever opened, marks nothing`() {
        val firstSeen = mapOf(buffer.key to now.toEpochMilli())

        assertThat(NewSettingsPolicy.newKeys(firstSeen, listOf(buffer), now, zone, hours = 0)).isEmpty()
        assertThat(NewSettingsPolicy.newKeys(null, listOf(buffer), now, zone, hours = 168)).isEmpty()
    }

    @Test
    fun `the choices run from six hours to thirty days, shortest first`() {
        assertThat(NewSettingsPolicy.HOUR_OPTIONS).containsExactly(6, 12, 24, 72, 168, 336, 720).inOrder()
    }

    @Test
    fun `every settings key in the index is unique, so first-seen dates cannot collide`() {
        val keys = SettingsIndex.all.map { it.key }
        assertThat(keys).containsNoDuplicates()
    }
}
