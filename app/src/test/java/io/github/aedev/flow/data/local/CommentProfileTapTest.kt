package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CommentProfileTapTest {
    @Test
    fun `every choice comes back as it was stored`() {
        CommentProfileTap.entries.forEach { assertThat(CommentProfileTap.fromStored(it.name)).isEqualTo(it) }
    }

    @Test
    fun `an unset or unknown choice opens profiles with a tap`() {
        assertThat(CommentProfileTap.fromStored(null)).isEqualTo(CommentProfileTap.TAP)
        assertThat(CommentProfileTap.fromStored("TRIPLE_TAP")).isEqualTo(CommentProfileTap.TAP)
    }
}
