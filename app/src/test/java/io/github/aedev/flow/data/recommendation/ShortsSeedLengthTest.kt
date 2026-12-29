package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.shorts.toShortsSeed
import org.junit.Assert.assertEquals
import org.junit.Test

/** A reel of a few seconds is over before the viewer has decided, so it opens a chain only when nothing better can. */
class ShortsSeedLengthTest {
    private val now = 1_700_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    private fun watched(
        id: String,
        lengthMs: Long,
        ageDays: Int = 0,
        percent: Double = 100.0,
    ) = ShortsSeedInput(id, "UC-$id", ShortsSeedSource.WATCHED, now - ageDays * day, percent, lengthMs)

    private fun pick(vararg seeds: ShortsSeedInput) = ShortsSeedSelector.select(seeds.toList(), maxSeeds = 1, now = now)

    @Test
    fun `a longer reel finished earlier goes before a few seconds that ran out last`() {
        assertEquals(listOf("long"), pick(watched("clip", 4_600L), watched("long", 34_000L, ageDays = 1)))
        assertEquals(listOf("old"), pick(watched("clip", 14_000L), watched("old", 15_000L, ageDays = 200)))
    }

    @Test
    fun `most of a longer reel and any chosen reel go before it too`() {
        assertEquals(listOf("most"), pick(watched("clip", 4_600L), watched("most", 60_000L, percent = 65.0)))
        ShortsSeedSource.entries.minus(ShortsSeedSource.WATCHED).forEach { source ->
            assertEquals(listOf("chosen"), pick(watched("clip", 4_600L), ShortsSeedInput("chosen", "UCa", source, now)))
        }
    }

    @Test
    fun `it still opens a chain when there is nothing else`() {
        assertEquals(listOf("clip"), pick(watched("clip", 4_600L)))
    }

    @Test
    fun `a reel of unknown length counts as before`() {
        assertEquals(listOf("unknown"), pick(watched("unknown", 0L), watched("long", 34_000L, ageDays = 3)))
    }

    @Test
    fun `the history hands the length over`() {
        val row = VideoHistoryEntry("clip", 4_600L, 4_600L, now, "", "", channelId = "UCa", isShort = true)

        assertEquals(ShortsSeedInput("clip", "UCa", ShortsSeedSource.WATCHED, now, 100.0, 4_600L), row.toShortsSeed())
    }
}
