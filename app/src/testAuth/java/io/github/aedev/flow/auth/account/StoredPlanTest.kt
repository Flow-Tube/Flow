package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StoredPlanTest {
    private val plan = StoredPlan("digest", premium = true, readAtMs = 1_000L)

    @Test
    fun `a plan comes back as it was kept`() {
        assertThat(StoredPlan.decode(plan.encode())).isEqualTo(plan)
        assertThat(StoredPlan.decode(null)).isNull()
        assertThat(StoredPlan.decode("digest|maybe|1")).isNull()
        assertThat(StoredPlan.decode("digest|true")).isNull()
    }

    @Test
    fun `a plan is read again after a day, or when the clock went back`() {
        assertThat(plan.isStale(1_000L + StoredPlan.PLAN_FRESH_MS - 1)).isFalse()
        assertThat(plan.isStale(1_000L + StoredPlan.PLAN_FRESH_MS)).isTrue()
        assertThat(plan.isStale(0L)).isTrue()
    }
}
