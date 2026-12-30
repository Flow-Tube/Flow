package io.github.aedev.flow.innertube

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class VideoTitleTest {
    private fun titleOf(body: String) = runCatching { Json.parseToJsonElement(body).jsonObject.toVideoTitle() }

    @Test
    fun `a video that can't play here still names itself`() {
        val body = """{"playabilityStatus":{"status":"UNPLAYABLE"},"videoDetails":{"title":" community notes are lethal "}}"""

        assertThat(titleOf(body).getOrThrow()).isEqualTo("community notes are lethal")
    }

    @Test
    fun `a video that does not exist has no title`() {
        assertThat(titleOf("""{"playabilityStatus":{"status":"ERROR"}}""").getOrThrow()).isNull()
    }

    @Test
    fun `a bot check is a failure to ask again, not a missing title`() {
        assertThat(titleOf("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}""").isFailure).isTrue()
        assertThat(titleOf("{}").isFailure).isTrue()
    }
}
