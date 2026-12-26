package io.github.aedev.flow.ui.screens.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RestorePopupPolicyTest {
    @Test
    fun `the closed entry is dismissed at the position it was closed at`() {
        val key = RestorePopupPolicy.dismissKey("abc", 45_000L)

        assertThat(RestorePopupPolicy.isDismissed(key, "abc", 45_000L)).isTrue()
    }

    @Test
    fun `watching further brings the popup back`() {
        val key = RestorePopupPolicy.dismissKey("abc", 45_000L)

        assertThat(RestorePopupPolicy.isDismissed(key, "abc", 55_000L)).isFalse()
    }

    @Test
    fun `another video is never dismissed`() {
        val key = RestorePopupPolicy.dismissKey("abc", 45_000L)

        assertThat(RestorePopupPolicy.isDismissed(key, "xyz", 45_000L)).isFalse()
        assertThat(RestorePopupPolicy.isDismissed(null, "abc", 45_000L)).isFalse()
    }
}
