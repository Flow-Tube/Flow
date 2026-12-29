package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class WatchPageRatingTest {
    private fun page(
        status: String,
        loggedOut: String = "false",
    ) = Json.parseToJsonElement(
        """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":$loggedOut}},""" +
            """"contents":{"results":[{"likeStatusEntity":{"key":"k","likeStatus":"$status"}}]}}""",
    )

    @Test
    fun `the account's rating is read only from a page answered for it`() {
        assertThat(accountDislikes(page("DISLIKE"))).isTrue()
        assertThat(accountDislikes(page("LIKE"))).isFalse()
        assertThat(accountDislikes(page("INDIFFERENT", loggedOut = "true"))).isNull()
        assertThat(accountDislikes(Json.parseToJsonElement("{}"))).isNull()
    }

    @Test
    fun `a dislike made in YouTube's apps shows in Flow, over a like too`() {
        assertThat(dislikeChange(onAccount = true, local = null, known = false)).isEqualTo(DislikeChange.SET)
        assertThat(dislikeChange(onAccount = true, local = "LIKED", known = false)).isEqualTo(DislikeChange.SET)
        assertThat(dislikeChange(onAccount = true, local = "DISLIKED", known = true)).isNull()
    }

    @Test
    fun `a dislike taken back there goes in Flow, one the account never had stays`() {
        assertThat(dislikeChange(onAccount = false, local = "DISLIKED", known = true)).isEqualTo(DislikeChange.CLEAR)
        assertThat(dislikeChange(onAccount = false, local = "DISLIKED", known = false)).isNull()
        assertThat(dislikeChange(onAccount = false, local = "LIKED", known = true)).isNull()
    }
}
