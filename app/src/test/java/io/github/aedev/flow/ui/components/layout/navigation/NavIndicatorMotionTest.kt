package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.ui.util.unpackFloat1
import androidx.compose.ui.util.unpackFloat2
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NavIndicatorMotionTest {
    @Test
    fun `a stretched span widens evenly about its middle`() {
        val span = stretchSpan(start = 100f, end = 200f, scale = 1.14f)

        assertThat(unpackFloat1(span)).isWithin(0.001f).of(93f)
        assertThat(unpackFloat2(span)).isWithin(0.001f).of(207f)
    }

    @Test
    fun `a span at rest keeps its edges`() {
        val span = stretchSpan(start = 40f, end = 88f, scale = 1f)

        assertThat(unpackFloat1(span)).isEqualTo(40f)
        assertThat(unpackFloat2(span)).isEqualTo(88f)
    }
}
