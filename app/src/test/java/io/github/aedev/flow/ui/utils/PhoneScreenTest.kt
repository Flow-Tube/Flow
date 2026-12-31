package io.github.aedev.flow.ui.utils

import android.view.Surface
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhoneScreenTest {
    private fun isPhone(
        smallestWidthDp: Int = 527,
        isPortrait: Boolean = false,
        rotation: Int = Surface.ROTATION_90,
        windowShared: Boolean = false,
    ) = isPhoneScreen(smallestWidthDp, isPortrait, rotation, windowShared)

    @Test
    fun `a phone counts as one held either way`() {
        assertThat(isPhone(isPortrait = true, rotation = Surface.ROTATION_0)).isTrue()
        assertThat(isPhone(isPortrait = false, rotation = Surface.ROTATION_90)).isTrue()
        assertThat(isPhone(isPortrait = false, rotation = Surface.ROTATION_270)).isTrue()
    }

    @Test
    fun `a tablet or an unfolded foldable is not a phone`() {
        assertThat(isPhone(smallestWidthDp = 600)).isFalse()
    }

    @Test
    fun `a small screen built sideways is not a phone`() {
        assertThat(isPhone(smallestWidthDp = 540, isPortrait = false, rotation = Surface.ROTATION_0)).isFalse()
        assertThat(isPhone(smallestWidthDp = 540, isPortrait = false, rotation = Surface.ROTATION_180)).isFalse()
    }

    @Test
    fun `a shared window is judged by its size alone`() {
        assertThat(isPhone(windowShared = true)).isFalse()
    }
}
