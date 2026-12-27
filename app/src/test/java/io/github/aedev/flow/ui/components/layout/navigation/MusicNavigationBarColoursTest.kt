package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import org.junit.Test

class MusicNavigationBarColoursTest {
    private val scheme = darkColorScheme(surface = Color.DarkGray, surfaceContainer = Color.Gray, primary = Color.Cyan)

    @Test
    fun `a black player gives the bar a black container and keeps its accent`() {
        val bar = scheme.forNavigationBar(MusicPlayerBackgroundStyle.BLACK)

        assertThat(bar.surface).isEqualTo(Color.Black)
        assertThat(bar.surfaceContainer).isEqualTo(Color.Black)
        assertThat(bar.primary).isEqualTo(Color.Cyan)
    }

    @Test
    fun `every other background leaves the player's colours as they are`() {
        (MusicPlayerBackgroundStyle.entries - MusicPlayerBackgroundStyle.BLACK).forEach { style ->
            assertThat(scheme.forNavigationBar(style)).isSameInstanceAs(scheme)
        }
    }
}
