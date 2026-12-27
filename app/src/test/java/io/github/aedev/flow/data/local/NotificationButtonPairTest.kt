package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NotificationButtonPairTest {
    @Test
    fun `Close is there by default only where Android pins a paused card`() {
        assertThat(NotificationButtonPair.videoDefault(sdk = 30)).isEqualTo(NotificationButtonPair.REPEAT_CLOSE)
        assertThat(NotificationButtonPair.musicDefault(sdk = 32)).isEqualTo(NotificationButtonPair.LIKE_CLOSE)
        assertThat(NotificationButtonPair.videoDefault(sdk = 33)).isEqualTo(NotificationButtonPair.REPEAT_SHUFFLE)
        assertThat(NotificationButtonPair.musicDefault(sdk = 36)).isEqualTo(NotificationButtonPair.REPEAT_SHUFFLE)
    }

    @Test
    fun `a stored choice that does not fit falls back to the default`() {
        val default = NotificationButtonPair.REPEAT_CLOSE
        val video = NotificationButtonPair.forVideo

        assertThat(NotificationButtonPair.parse("SHUFFLE_CLOSE", video, default)).isEqualTo(NotificationButtonPair.SHUFFLE_CLOSE)
        assertThat(NotificationButtonPair.parse("LIKE_CLOSE", video, default)).isEqualTo(default)
        assertThat(NotificationButtonPair.parse("gone", video, default)).isEqualTo(default)
        assertThat(NotificationButtonPair.parse(null, video, default)).isEqualTo(default)
    }
}
