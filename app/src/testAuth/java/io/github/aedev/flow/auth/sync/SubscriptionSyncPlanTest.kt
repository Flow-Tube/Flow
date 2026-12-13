package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.data.model.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionSyncPlanTest {
    private fun channel(id: String) = Channel(id = id, name = id, thumbnailUrl = "", subscriberCount = 0)

    private val lastRead = SubscriptionSyncRecord(seen = setOf("a", "b"), scanAtMs = 1_000L)

    @Test
    fun `the first read only adds what the account follows`() {
        val plan =
            planSubscriptionSync(listOf(channel("a"), channel("b")), local = mapOf("a" to 0L, "local" to 0L), emptyMap(), record = null)

        assertEquals(listOf("b"), plan.add.map { it.id })
        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.pending.isEmpty())
    }

    @Test
    fun `a follow dropped in YouTube's apps is dropped in Flow once two reads agree`() {
        val local = mapOf("a" to 0L, "b" to 0L, "local" to 0L)

        val first = planSubscriptionSync(listOf(channel("a")), local, emptyMap(), lastRead)
        assertEquals(setOf("b"), first.pending)
        assertTrue(first.remove.isEmpty())

        val second =
            planSubscriptionSync(listOf(channel("a")), local, emptyMap(), lastRead.copy(seen = setOf("a"), pending = first.pending))
        assertEquals(setOf("b"), second.remove)
    }

    @Test
    fun `a follow made in Flow since the last read is kept even if the account lacks it`() {
        val plan =
            planSubscriptionSync(listOf(channel("a")), mapOf("a" to 0L, "b" to 2_000L), emptyMap(), lastRead.copy(pending = setOf("b")))

        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.pending.isEmpty())
    }

    @Test
    fun `a drop made in Flow since the last read wins and is sent to the account`() {
        val plan = planSubscriptionSync(listOf(channel("a"), channel("b")), mapOf("a" to 0L), mapOf("b" to 2_000L), lastRead)

        assertTrue(plan.add.isEmpty())
        assertEquals(setOf("b"), plan.unsubscribeOnAccount)
    }

    @Test
    fun `an artist Flow follows under its page id matches the channel the account follows`() {
        val record = lastRead.copy(seen = setOf("a", "artist-channel"), aliases = mapOf("artist-channel" to "artist-page"))

        val following =
            planSubscriptionSync(listOf(channel("a"), channel("artist-channel")), mapOf("a" to 0L, "artist-page" to 0L), emptyMap(), record)
        assertTrue(following.add.isEmpty())

        val dropped = planSubscriptionSync(listOf(channel("a")), mapOf("a" to 0L, "artist-page" to 0L), emptyMap(), record)
        assertEquals(setOf("artist-page"), dropped.pending)
    }
}
