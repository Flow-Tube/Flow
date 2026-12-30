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
            planSubscriptionSync(
                listOf(channel("a"), channel("b")),
                local = mapOf("a" to 0L, "local" to 0L),
                emptyMap(),
                record = null,
                nowMs = NOW,
            )

        assertEquals(listOf("b"), plan.add.map { it.id })
        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.pending.isEmpty())
    }

    @Test
    fun `a follow dropped in YouTube's apps is dropped in Flow once two reads agree`() {
        val local = mapOf("a" to 0L, "b" to 0L, "local" to 0L)

        val first = planSubscriptionSync(listOf(channel("a")), local, emptyMap(), lastRead, NOW)
        assertEquals(setOf("b"), first.pending)
        assertTrue(first.remove.isEmpty())

        val second =
            planSubscriptionSync(listOf(channel("a")), local, emptyMap(), lastRead.copy(seen = setOf("a"), pending = first.pending), NOW)
        assertEquals(setOf("b"), second.remove)
    }

    @Test
    fun `a follow made in Flow since the last read is kept even if the account lacks it`() {
        val plan =
            planSubscriptionSync(
                listOf(channel("a")),
                mapOf("a" to 0L, "b" to 2_000L),
                emptyMap(),
                lastRead.copy(pending = setOf("b")),
                NOW,
            )

        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.pending.isEmpty())
    }

    @Test
    fun `a drop made in Flow since the last read wins and is sent to the account`() {
        val plan = planSubscriptionSync(listOf(channel("a"), channel("b")), mapOf("a" to 0L), mapOf("b" to 2_000L), lastRead, NOW)

        assertTrue(plan.add.isEmpty())
        assertEquals(setOf("b"), plan.unsubscribeOnAccount)
    }

    @Test
    fun `an artist Flow follows under its page id matches the channel the account follows`() {
        val record = lastRead.copy(seen = setOf("a", "artist-channel"), aliases = mapOf("artist-channel" to "artist-page"))

        val following =
            planSubscriptionSync(
                listOf(channel("a"), channel("artist-channel")),
                mapOf("a" to 0L, "artist-page" to 0L),
                emptyMap(),
                record,
                NOW,
            )
        assertTrue(following.add.isEmpty())

        val dropped = planSubscriptionSync(listOf(channel("a")), mapOf("a" to 0L, "artist-page" to 0L), emptyMap(), record, NOW)
        assertEquals(setOf("artist-page"), dropped.pending)
    }

    @Test
    fun `a follow YouTube took and lists no longer is dropped, though no read ever listed it`() {
        val sent = lastRead.copy(sentAt = mapOf("new" to 2_000L))
        val local = mapOf("a" to 0L, "b" to 0L, "new" to 1_500L)
        val account = listOf(channel("a"), channel("b"))

        assertTrue(planSubscriptionSync(account, local, emptyMap(), sent, 2_000L + NEW_FOLLOW_SETTLE_MS - 1).pending.isEmpty())

        val now = 2_000L + NEW_FOLLOW_SETTLE_MS
        val first = planSubscriptionSync(account, local, emptyMap(), sent, now)
        assertEquals(setOf("new"), first.pending)
        assertTrue(first.confirmNow)
        val after = sent.afterRead(setOf("a", "b"), emptySet(), first, local.keys, now)
        assertEquals(setOf("new"), planSubscriptionSync(account, local, emptyMap(), after, now + 1).remove)
    }

    @Test
    fun `a follow YouTube took under an artist's other channel is dropped under the page Flow keeps it by`() {
        val record = lastRead.copy(aliases = mapOf("artist-channel" to "artist-page"), sentAt = mapOf("artist-channel" to 2_000L))
        val local = mapOf("a" to 0L, "b" to 0L, "artist-page" to 1_500L)

        val plan = planSubscriptionSync(listOf(channel("a"), channel("b")), local, emptyMap(), record, NOW)

        assertEquals(setOf("artist-page"), plan.pending)
    }

    @Test
    fun `an import counts as the first read, so a channel dropped right after it leaves Flow`() {
        val imported = SubscriptionSyncRecord(seen = setOf("a", "b"), scanAtMs = 1_000L)
        val local = mapOf("a" to 900L, "b" to 900L)

        val first = planSubscriptionSync(listOf(channel("a")), local, emptyMap(), imported, NOW)
        val after = imported.afterRead(setOf("a"), emptySet(), first, local.keys, NOW)

        assertEquals(setOf("b"), planSubscriptionSync(listOf(channel("a")), local, emptyMap(), after, NOW).remove)
    }

    @Test
    fun `a bell or an artist noted before the first read never sends old drops to the account`() {
        val noted =
            listOf(
                SubscriptionSyncRecord(pendingBells = mapOf("a" to true)),
                SubscriptionSyncRecord(aliases = mapOf("artist-channel" to "artist-page")),
            )

        noted.forEach { record ->
            val plan = planSubscriptionSync(listOf(channel("a"), channel("old")), mapOf("a" to 0L), mapOf("old" to 500L), record, NOW)

            assertTrue(plan.unsubscribeOnAccount.isEmpty())
            assertEquals(listOf("old"), plan.add.map { it.id })
        }
    }

    @Test
    fun `an answer listing nothing takes nothing away and is not remembered`() {
        val known = (1..CONFIRM_NOW_MAX + 1).mapTo(HashSet()) { "c$it" }
        val record = SubscriptionSyncRecord(seen = known, scanAtMs = 1_000L)
        val local = known.associateWith { 0L }

        val plan = planSubscriptionSync(emptyList(), local, emptyMap(), record, NOW)

        assertTrue(plan.remove.isEmpty() && plan.pending.isEmpty())
        assertEquals(record, record.afterRead(emptySet(), emptySet(), plan, local.keys, NOW))
    }

    @Test
    fun `the last few channels dropped on YouTube leave Flow at a later read, not at once`() {
        val local = mapOf("a" to 0L, "b" to 0L)

        val first = planSubscriptionSync(emptyList(), local, emptyMap(), lastRead, NOW)
        assertEquals(setOf("a", "b"), first.pending)
        assertTrue(!first.confirmNow)

        val after = lastRead.afterRead(emptySet(), emptySet(), first, local.keys, NOW)
        assertEquals(setOf("a", "b"), planSubscriptionSync(emptyList(), local, emptyMap(), after, NOW).remove)
    }

    @Test
    fun `many channels gone at once wait for a later read`() {
        val known = (1..CONFIRM_NOW_MAX + 1).mapTo(HashSet()) { "c$it" }
        val record = SubscriptionSyncRecord(seen = known + "a", scanAtMs = 1_000L)

        val plan = planSubscriptionSync(listOf(channel("a")), (known + "a").associateWith { 0L }, emptyMap(), record, NOW)

        assertEquals(known, plan.pending)
        assertTrue(!plan.confirmNow)
    }

    @Test
    fun `a follow waiting to be listed is forgotten once listed or dropped in Flow`() {
        val record = lastRead.copy(sentAt = mapOf("listed" to 1L, "dropped" to 1L, "waiting" to NOW))
        val local = mapOf("listed" to 0L, "waiting" to 0L)
        val plan = planSubscriptionSync(listOf(channel("listed")), local, emptyMap(), record, NOW)

        assertEquals(setOf("waiting"), record.afterRead(setOf("listed"), emptySet(), plan, local.keys, NOW).sentAt.keys)
    }

    @Test
    fun `a channel followed again on YouTube after Flow's drop reached it comes back, and is not dropped there`() {
        val record = lastRead.copy(dropSentAt = mapOf("b" to 2_000L))
        val dropped = mapOf("b" to 1_900L)
        val local = mapOf("a" to 0L)
        val account = listOf(channel("a"), channel("b"))

        val early = planSubscriptionSync(account, local, dropped, record, 2_000L + NEW_FOLLOW_SETTLE_MS - 1)
        assertTrue(early.add.isEmpty())
        assertTrue(early.unsubscribeOnAccount.isEmpty())

        val later = 2_000L + NEW_FOLLOW_SETTLE_MS
        val after = record.afterRead(setOf("a", "b"), emptySet(), early, local.keys, later - 1)
        val plan = planSubscriptionSync(account, local, dropped, after, later)
        assertEquals(listOf("b"), plan.add.map { it.id })
        assertTrue(plan.unsubscribeOnAccount.isEmpty())
        assertTrue(after.afterRead(setOf("a", "b"), emptySet(), plan, local.keys, later).dropSentAt.isEmpty())
    }

    @Test
    fun `a drop made in Flow after the last one YouTube took is still sent`() {
        val record = lastRead.copy(dropSentAt = mapOf("b" to 2_000L))

        val plan = planSubscriptionSync(listOf(channel("a"), channel("b")), mapOf("a" to 0L), mapOf("b" to 3_000L), record, NOW)

        assertEquals(setOf("b"), plan.unsubscribeOnAccount)
    }

    private companion object {
        const val NOW = 10_000_000L
    }
}
