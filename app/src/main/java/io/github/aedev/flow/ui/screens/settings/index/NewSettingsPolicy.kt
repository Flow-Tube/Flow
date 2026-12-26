package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Which settings are new (#1676). Flow notices a key it has not seen before on its own, so nothing has
 * to be tagged per release: the first run marks every key that exists as always known, and any key
 * that appears in a later build is new for a number of hours from the moment it was first seen.
 */
internal object NewSettingsPolicy {
    /** The time keys that existed before this feature are recorded with; far enough back to never be new. */
    const val ALWAYS_KNOWN = 0L

    val HOUR_OPTIONS = listOf(6, 12, 24, 72, 168, 336, 720)

    /** Builds before #2664 stored the epoch day; no epoch millisecond since 1970-01-01T02:46Z is this small. */
    private const val LEGACY_DAY_LIMIT = 10_000_000L

    /** [known] with every key of [keys] it lacks added as seen [now], and keys that left the index dropped. */
    fun record(
        known: Map<String, Long>?,
        keys: Collection<String>,
        now: Instant,
        zone: ZoneId,
    ): Map<String, Long> {
        if (known == null) return keys.associateWith { ALWAYS_KNOWN }
        return keys.associateWith { key -> known[key]?.let { firstSeenMillis(it, zone) } ?: now.toEpochMilli() }
    }

    /**
     * The keys to mark: each entry first seen within [hours] of [now], and the page rows that lead to
     * it, so the dot can be followed from the settings list down to the option.
     */
    fun newKeys(
        firstSeen: Map<String, Long>?,
        entries: List<SettingEntry>,
        now: Instant,
        zone: ZoneId,
        hours: Int,
    ): Set<String> {
        if (firstSeen == null || hours <= 0) return emptySet()
        val window = Duration.ofHours(hours.toLong())
        return buildSet {
            entries
                .filter { entry ->
                    firstSeen[entry.key]?.let { Instant.ofEpochMilli(firstSeenMillis(it, zone)).plus(window).isAfter(now) } == true
                }.forEach { entry ->
                    add(entry.key)
                    entry.destination.path
                        .filter { it != SettingsDestination.HOME }
                        .forEach { add(DestinationIndex.entry(it).key) }
                }
        }
    }

    /** A stored first-seen value as epoch milliseconds; an epoch day from an older build counts from its local midnight. */
    fun firstSeenMillis(
        stored: Long,
        zone: ZoneId,
    ): Long =
        if (stored in 1 until LEGACY_DAY_LIMIT) {
            LocalDate
                .ofEpochDay(stored)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        } else {
            stored
        }
}
