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
}
