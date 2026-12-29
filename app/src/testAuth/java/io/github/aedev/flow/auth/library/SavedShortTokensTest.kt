package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class SavedShortTokensTest {
    @Test
    fun `only the token that takes a Short out of Saved Shorts is used`() {
        val body =
            Json.parseToJsonElement(
                """{"items":[
                  {"shortsLockupViewModel":{"onTap":{"reelWatchEndpoint":{"videoId":"a"}},"menu":[
                    {"feedbackEndpoint":{"feedbackToken":"NOT-INTERESTED"}},
                    {"feedbackEndpoint":{"feedbackToken":"UNSAVE","actions":[{"update":{"playlistId":"YS"}}]}}]}},
                  {"shortsLockupViewModel":{"onTap":{"reelWatchEndpoint":{"videoId":"b"}},"menu":[
                    {"feedbackEndpoint":{"feedbackToken":"NOT-INTERESTED"}}]}}
                ]}""",
            )
        assertThat(parseSavedShortTokens(body)).containsExactly("a", "UNSAVE")
    }
}
