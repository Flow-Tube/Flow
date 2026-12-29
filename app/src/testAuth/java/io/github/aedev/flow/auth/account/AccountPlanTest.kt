package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class AccountPlanTest {
    private fun url(url: String) = """{"compactLinkRenderer":{"navigationEndpoint":{"urlEndpoint":{"url":"$url"}}}}"""

    private fun page(
        id: String,
        icon: String,
    ) = """{"compactLinkRenderer":{"icon":{"iconType":"$icon"},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""

    private fun plan(vararg entries: String) =
        parseAccountPlan(Json.parseToJsonElement("""{"sections":[{"items":[${entries.joinToString()}]}]}""").jsonObject)

    @Test
    fun `an offer means free, even beside memberships`() {
        assertThat(plan(url("https://www.youtube.com/music_premium?x=1"))).isEqualTo(AccountPlan.FREE)
        assertThat(plan(url("/paid_memberships"), url("/music_premium"))).isEqualTo(AccountPlan.FREE)
    }

    @Test
    fun `the offer is also told by the address behind its page`() {
        val offer =
            """{"compactLinkRenderer":{"icon":{"iconType":"UNLIMITED"},"navigationEndpoint":{"browseEndpoint":
            {"browseId":"SPunlimited","canonicalBaseUrl":"/music_premium"}}}}"""
        assertThat(plan(offer)).isEqualTo(AccountPlan.FREE)
    }

    @Test
    fun `memberships without an offer mean Premium`() {
        assertThat(plan(url("https://www.youtube.com/paid_memberships"))).isEqualTo(AccountPlan.PREMIUM)
        assertThat(plan(page("SPmemberships", "MONETIZATION_ON"))).isEqualTo(AccountPlan.PREMIUM)
    }

    @Test
    fun `anything else says nothing`() {
        assertThat(plan(page("SPunlimited", "UNLIMITED"), page("SPmemberships", "MONETIZATION_ON"))).isNull()
        assertThat(plan(page("FEmusic_history", "HISTORY"))).isNull()
    }

    @Test
    fun `YouTube Music's menu of a Premium account, as it came on 29 December`() {
        assertThat(plan(page("FEmemberships_and_purchases", "MONETIZATION_ON"), page("FEmusic_history", "WATCH_HISTORY")))
            .isEqualTo(AccountPlan.PREMIUM)
    }
}
