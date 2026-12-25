package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class BellSyncPlanTest {
    private val read = SubscriptionSyncRecord(bells = mapOf("a" to false, "b" to true), bellsAdopted = true)

    @Test
    fun `the first time, each side gets the other's bells and nothing is turned off`() {
        val account = mapOf("a" to true, "b" to false, "c" to true, "d" to false)
        val local = mapOf("a" to false, "b" to true, "c" to true, "d" to false)

        listOf(null, SubscriptionSyncRecord(), SubscriptionSyncRecord(bells = account)).forEach { record ->
            val plan = planBellSync(account, local, record, emptySet())

            assertThat(plan.set).containsExactly("a", true)
            assertThat(plan.send).containsExactly("b", true)
        }
    }

    @Test
    fun `the first time, a bell Flow is still sending or just sent is left to that`() {
        val waiting = SubscriptionSyncRecord(pendingBells = mapOf("a" to false))

        val plan = planBellSync(mapOf("a" to true, "b" to true), mapOf("a" to false, "b" to false), waiting, setOf("b"))

        assertThat(plan.set).isEmpty()
        assertThat(plan.send).containsExactly("a", false)
    }

    @Test
    fun `a bell changed on the account changes in Flow, and one that always differed stays`() {
        val plan = planBellSync(mapOf("a" to true, "b" to true), mapOf("a" to false, "b" to false), read, emptySet())

        assertThat(plan.set).containsExactly("a", true)
    }

    @Test
    fun `a bell changed in Flow wins and is sent until the account has it`() {
        val waiting = read.copy(pendingBells = mapOf("a" to true, "b" to false))

        val plan = planBellSync(mapOf("a" to true, "b" to true), mapOf("a" to true, "b" to false), waiting, emptySet())

        assertThat(plan.send).containsExactly("b", false)
        assertThat(plan.set).isEmpty()
    }

    @Test
    fun `a read older than the last send changes nothing, and a channel Flow does not follow is left out`() {
        val local = mapOf("a" to true)

        assertThat(planBellSync(mapOf("a" to false), local, read.copy(bells = mapOf("a" to true)), setOf("a")).set).isEmpty()
        assertThat(planBellSync(mapOf("new" to true), local, read, emptySet()).set).isEmpty()
    }

    @Test
    fun `the setting and its tokens are read from a channel row`() {
        fun item(
            icon: String,
            token: String,
        ) = """{"menuServiceItemRenderer":{"icon":{"iconType":"$icon"},"serviceEndpoint":{""" +
            """"modifyChannelNotificationPreferenceEndpoint":{"params":"$token"}}}}"""

        val row =
            """{"subscribeButton":{"subscribeButtonRenderer":{"notificationPreferenceButton":{
            "subscriptionNotificationToggleButtonRenderer":{"currentStateId":3,"states":[
            {"stateId":2,"state":{"buttonRenderer":{"icon":{"iconType":"NOTIFICATIONS_ACTIVE"}}}},
            {"stateId":3,"state":{"buttonRenderer":{"icon":{"iconType":"NOTIFICATIONS_NONE"}}}}],
            "command":{"items":[${item("NOTIFICATIONS_ACTIVE", "all")},${item("NOTIFICATIONS_NONE", "some")},
            ${item("NOTIFICATIONS_OFF", "none")},{"menuServiceItemRenderer":{"icon":{"iconType":"PERSON_MINUS"}}}]}}}}}}"""

        val bell = accountBell(Json.parseToJsonElement(row))!!

        assertThat(bell.setting).isEqualTo(BellSetting.PERSONALIZED)
        assertThat(bell.tokens).containsExactly(BellSetting.ALL, "all", BellSetting.PERSONALIZED, "some", BellSetting.NONE, "none")
        assertThat(accountBell(Json.parseToJsonElement("{}"))).isNull()
    }
}
