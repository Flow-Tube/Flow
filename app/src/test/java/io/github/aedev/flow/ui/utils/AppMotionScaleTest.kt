package io.github.aedev.flow.ui.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppMotionScaleTest {
    @Test
    fun `system animations off stay off unless the user keeps them`() {
        assertThat(appScaleFactor(system = 0f, keep = false)).isEqualTo(0f)
        assertThat(appScaleFactor(system = 0f, keep = true)).isEqualTo(1f)
    }

    @Test
    fun `a faster or slower system scale is left alone either way`() {
        listOf(0.5f, 1f, 1.5f, 2f, 10f).forEach { scale ->
            assertThat(appScaleFactor(system = scale, keep = false)).isEqualTo(scale)
            assertThat(appScaleFactor(system = scale, keep = true)).isEqualTo(scale)
        }
    }
}
