package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class WatchLaterSyncPlanTest {
    private val now = 10 * WATCH_LATER_SETTLE_MS

    @Test
    fun `a video taken out in YouTube's apps leaves Flow's list`() {
        val plan =
            planWatchLaterSync(
                own = mapOf("gone" to 0L, "there" to 0L),
                held = mapOf("gone" to false, "there" to true),
                record = WatchLaterSyncRecord(setOf("gone", "there")),
                nowMs = now,
            )

        assertThat(plan.remove).containsExactly("gone")
        assertThat(plan.seen).containsExactly("there")
    }

    @Test
    fun `a video the account never held stays in Flow`() {
        val plan = planWatchLaterSync(mapOf("flow only" to 0L), mapOf("flow only" to false), WatchLaterSyncRecord(), now)

        assertThat(plan.remove).isEmpty()
        assertThat(plan.seen).isEmpty()
    }

    @Test
    fun `a video just saved, or one YouTube gave no answer for, stays and is remembered`() {
        val plan =
            planWatchLaterSync(
                own = mapOf("saved again" to now - 1_000L, "unanswered" to 0L),
                held = mapOf("saved again" to false),
                record = WatchLaterSyncRecord(setOf("saved again", "unanswered")),
                nowMs = now,
            )

        assertThat(plan.remove).isEmpty()
        assertThat(plan.seen).containsExactly("saved again", "unanswered")
    }

    @Test
    fun `the list is gone through a few videos a run, longest unasked first`() {
        val own = mapOf("old" to 1L, "new" to 5L, "asked" to 9L, "never" to 3L)
        val record = WatchLaterSyncRecord(askedAt = mapOf("asked" to 100L, "old" to 50L))

        assertThat(watchLaterToAsk(own, record, budget = 3)).containsExactly("new", "never", "old").inOrder()
        assertThat(watchLaterToAsk(own, null, budget = 9)).containsExactly("asked", "new", "never", "old").inOrder()
    }

    @Test
    fun `the answer is read from Watch later's own row`() {
        fun body(rows: String) = Json.parseToJsonElement("""{"contents":[{"addToPlaylistRenderer":{"playlists":[$rows]}}]}""").jsonObject

        fun row(
            id: String,
            held: String,
        ) = """{"playlistAddToOptionRenderer":{"playlistId":"$id","containsSelectedVideos":"$held"}}"""

        assertThat(watchLaterHeld(body(row("PL1", "NONE") + "," + row("WL", "ALL")))).isTrue()
        assertThat(watchLaterHeld(body(row("PL1", "ALL") + "," + row("WL", "NONE")))).isFalse()
        assertThat(watchLaterHeld(body(row("PL1", "ALL")))).isNull()
    }
}
