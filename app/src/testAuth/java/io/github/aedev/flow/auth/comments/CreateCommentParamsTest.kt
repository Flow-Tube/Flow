package io.github.aedev.flow.auth.comments

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Base64

class CreateCommentParamsTest {
    @Test
    fun `encodes the video id as field 2 in unpadded base64url`() {
        val params = YouTubeComments.createCommentParams("dQw4w9WgXcQ")

        assertThat(params).doesNotContain("=")
        val bytes = Base64.getUrlDecoder().decode(params)
        assertThat(bytes[0].toInt()).isEqualTo(0x12)
        assertThat(bytes[1].toInt()).isEqualTo(11)
        assertThat(String(bytes, 2, 11, Charsets.UTF_8)).isEqualTo("dQw4w9WgXcQ")
    }
}
