package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.auth.session.AccountDisplay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class AccountMenuTest {
    @Test
    fun `reads name, handle, email and the largest avatar`() {
        val response =
            Json
                .parseToJsonElement(
                    """
                    {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
                      "accountName":{"simpleText":"Sam Test"},
                      "email":{"runs":[{"text":"s"},{"text":"@example.com"}]},
                      "channelHandle":{"runs":[{"text":"@samtest"}]},
                      "accountPhoto":{"thumbnails":[{"url":"https://a/48"},{"url":"https://a/88"}]}}}}}}}]}
                    """.trimIndent(),
                ).jsonObject

        assertThat(parseAccountMenu(response)).isEqualTo(AccountDisplay("Sam Test", "@samtest", "s@example.com", "https://a/88"))
    }

    @Test
    fun `a menu without an active account names nobody`() {
        assertThat(parseAccountMenu(Json.parseToJsonElement("""{"actions":[]}""").jsonObject)).isNull()
        assertThat(parseAccountMenu(Json.parseToJsonElement("""{"responseContext":{}}""").jsonObject)).isNull()
    }

    @Test
    fun `reads the channel the account acts as from the Your channel link`() {
        val response =
            Json
                .parseToJsonElement(
                    """
                    {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
                      "header":{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Sam Test"}}},
                      "sections":[{"multiPageMenuSectionRenderer":{"items":[
                        {"compactLinkRenderer":{"icon":{"iconType":"ACCOUNT_BOX"},"title":{"simpleText":"Your channel"},
                          "navigationEndpoint":{"browseEndpoint":{"browseId":"UCsamtest"}}}},
                        {"compactLinkRenderer":{"icon":{"iconType":"SETTINGS"},
                          "navigationEndpoint":{"browseEndpoint":{"browseId":"SPaccount_overview"}}}}
                      ]}}]}}}}]}
                    """.trimIndent(),
                ).jsonObject

        assertThat(parseAccountMenu(response)?.channelId).isEqualTo("UCsamtest")
    }

    @Test
    fun `an account without a channel has no channel id`() {
        val response =
            Json
                .parseToJsonElement(
                    """
                    {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
                      "header":{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Sam Test"}}},
                      "sections":[{"multiPageMenuSectionRenderer":{"items":[
                        {"compactLinkRenderer":{"title":{"simpleText":"Create a channel"},"navigationEndpoint":{"createChannelEndpoint":{}}}}
                      ]}}]}}}}]}
                    """.trimIndent(),
                ).jsonObject

        assertThat(parseAccountMenu(response)?.channelId).isNull()
    }
}
