package io.github.aedev.flow.ui.screens.player.state

import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TabletopPlayerLayoutTest {
    private val window = DpSize(400.dp, 800.dp)
    private val density = Density(2.5f)

    private fun hinge(
        top: Float,
        bottom: Float = top,
        vertical: Boolean = false,
        flat: Boolean = false,
    ) = HingeInfo(
        bounds = Rect(0f, top, 1000f, bottom),
        isFlat = flat,
        isVertical = vertical,
        isSeparating = !flat,
        isOccluding = bottom > top,
    )

    @Test
    fun `a zero-height crease splits the window at its reported position`() {
        val posture = Posture(isTabletop = true, hingeList = listOf(hinge(950f)))
        val layout = checkNotNull(tabletopPlayerLayout(posture, window, density))

        assertThat(layout.videoHeight).isEqualTo(380.dp)
        assertThat(layout.controlsHeight).isEqualTo(420.dp)
        assertThat(layout.portraitVideo).isFalse()
        assertThat(layout.portraitControls).isTrue()
    }

    @Test
    fun `both panes clear a physical hinge even when a different fold is listed first`() {
        val folds = listOf(hinge(500f, flat = true), hinge(700f, vertical = true), hinge(900f, 960f))
        val posture = Posture(isTabletop = true, hingeList = folds)
        val layout = checkNotNull(tabletopPlayerLayout(posture, window, density))

        assertThat(layout.videoHeight).isEqualTo(360.dp)
        assertThat(layout.controlsHeight).isEqualTo(416.dp)
    }

    @Test
    fun `a flat screen or book fold never gets the split player`() {
        val flat = Posture(hingeList = listOf(hinge(1000f, flat = true)))
        val book = Posture(hingeList = listOf(hinge(1000f, vertical = true)))

        assertThat(tabletopPlayerLayout(Posture(), window, density)).isNull()
        assertThat(tabletopPlayerLayout(flat, window, density)).isNull()
        assertThat(tabletopPlayerLayout(book, window, density)).isNull()
    }

    @Test
    fun `missing or stale hinge bounds cannot leave an empty pane during rotation`() {
        assertThat(tabletopPlayerLayout(Posture(isTabletop = true), window, density)).isNull()
        for (fold in listOf(hinge(0f), hinge(1900f, 2000f), hinge(2300f), hinge(950f, 900f), hinge(Float.NaN))) {
            val posture = Posture(isTabletop = true, hingeList = listOf(fold))
            assertThat(tabletopPlayerLayout(posture, window, density)).isNull()
        }
    }
}
