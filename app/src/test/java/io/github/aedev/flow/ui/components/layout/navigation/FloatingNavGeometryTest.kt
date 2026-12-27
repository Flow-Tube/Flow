package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.unpackFloat1
import androidx.compose.ui.util.unpackFloat2
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.NavBarLabels
import org.junit.Test

class FloatingNavGeometryTest {
    private val metrics =
        FloatingNavMetrics(
            iconItem = 48f,
            icon = 24f,
            labelledStart = 16f,
            iconLabelGap = 8f,
            labelledEnd = 20f,
            namedItemMin = 64f,
            namedItemPadding = 16f,
            plainItem = 56f,
            gap = 2f,
        )

    private fun geometry(
        names: List<Float> = listOf(40f, 44f, 42f, 34f, 50f),
        open: Int = 0,
        labels: NavBarLabels = NavBarLabels.SELECTED,
        maxWidth: Float = 320f,
        collapsed: Boolean = false,
    ) = floatingNavGeometry(names, open, labels, maxWidth, collapsed, metrics)

    private fun FloatingNavGeometry.edges(position: Float): Pair<Float, Float> {
        val starts = starts.toFloatArray()
        val widths = widths.toFloatArray()
        return indicatorEdge(position, starts, widths, end = false) to indicatorEdge(position, starts, widths, end = true)
    }

    private fun fit(
        start: Float,
        end: Float,
    ): Pair<Float, Float> {
        val packed = fitIndicator(start, end, total = 300f, minWidth = 48f)
        return unpackFloat1(packed) to unpackFloat2(packed)
    }

    @Test
    fun `the open tab is named beside its icon and the rest stay icon sized`() {
        val g = geometry(open = 1)

        assertThat(g.names).isEqualTo(FloatingNavNames.BESIDE_OPEN)
        assertThat(g.widths).containsExactly(48f, 16f + 24f + 8f + 44f + 20f, 48f, 48f, 48f).inOrder()
        assertThat(g.edges(1f)).isEqualTo(g.starts[1] to g.starts[1] + g.widths[1])
    }

    @Test
    fun `items are laid out in order with a gap between them`() {
        val g = geometry(open = 0)

        assertThat(g.starts[0]).isEqualTo(0f)
        assertThat(g.starts[1]).isEqualTo(g.widths[0] + 2f)
        assertThat(g.width).isEqualTo(g.widths.sum() + 4 * 2f)
    }

    @Test
    fun `a name that does not fit drops every name and keeps the indicator on the open tab`() {
        val g = geometry(open = 4, maxWidth = 280f)

        assertThat(g.names).isEqualTo(FloatingNavNames.NONE)
        assertThat(g.widths.toSet()).containsExactly(48f)
        assertThat(g.edges(4f)).isEqualTo(g.starts[4] to g.starts[4] + 48f)
    }

    @Test
    fun `icons only use the roomier item when it fits`() {
        assertThat(geometry(labels = NavBarLabels.NEVER).widths.toSet()).containsExactly(56f)
        assertThat(geometry(labels = NavBarLabels.NEVER, maxWidth = 250f).widths.toSet()).containsExactly(48f)
    }

    @Test
    fun `names under the icons put the indicator over the whole open tab, name included`() {
        val g = geometry(open = 2, labels = NavBarLabels.ALWAYS, maxWidth = 400f)

        assertThat(g.names).isEqualTo(FloatingNavNames.BELOW)
        assertThat(g.widths).containsExactly(64f, 64f, 64f, 64f, 66f).inOrder()
        assertThat(g.edges(2f)).isEqualTo(g.starts[2] to g.starts[2] + g.widths[2])
    }

    @Test
    fun `a squeezed bar with names under the icons still covers each whole tab`() {
        val g = geometry(open = 4, labels = NavBarLabels.ALWAYS, maxWidth = 300f)

        g.widths.indices.forEach { index ->
            assertThat(g.edges(index.toFloat())).isEqualTo(g.starts[index] to g.starts[index] + g.widths[index])
        }
        val (start, end) = g.edges(4f)
        assertThat(end - start).isWithin(0.001f).of((300f - 8f) / 5f)
    }

    @Test
    fun `names under the icons share the width when they do not fit`() {
        val g = geometry(labels = NavBarLabels.ALWAYS, maxWidth = 300f)

        assertThat(g.widths.toSet()).containsExactly((300f - 8f) / 5f)
    }

    @Test
    fun `collapsing folds the bar down to the open icon`() {
        val g = geometry(open = 3, collapsed = true)

        assertThat(g.widths).containsExactly(0f, 0f, 0f, 48f, 0f).inOrder()
        assertThat(g.width).isEqualTo(48f)
        assertThat(g.edges(3f)).isEqualTo(g.starts[3] to g.starts[3] + 48f)
    }

    @Test
    fun `the item at a point is the one whose centre is nearest, skipping folded ones`() {
        val g = geometry(open = 0)

        assertThat(g.itemAt(0f)).isEqualTo(0)
        assertThat(g.itemAt(g.starts[2] + 10f)).isEqualTo(2)
        assertThat(g.itemAt(g.width + 100f)).isEqualTo(4)
        assertThat(geometry(open = 3, collapsed = true).itemAt(0f)).isEqualTo(3)
    }

    @Test
    fun `between two tabs each indicator edge blends the two tabs' edges`() {
        val g = geometry(open = 1)

        val (start, end) = g.edges(0.5f)
        assertThat(start).isWithin(0.001f).of(g.starts[1] / 2f)
        assertThat(end).isWithin(0.001f).of(48f + (g.starts[1] + g.widths[1] - 48f) / 2f)
    }

    @Test
    fun `past either end an edge carries on by that end tab's width`() {
        val g = geometry(open = 0, labels = NavBarLabels.NEVER)

        assertThat(g.edges(-0.25f).first).isWithin(0.001f).of(-14f)
        assertThat(g.edges(4.25f).second).isWithin(0.001f).of(g.width + 14f)
    }

    @Test
    fun `an overshoot presses against the row's ends instead of leaving the row`() {
        assertThat(fit(-21f, 40f)).isEqualTo(0f to 48f)
        assertThat(fit(-21f, 90f)).isEqualTo(0f to 90f)
        assertThat(fit(250f, 321f)).isEqualTo(250f to 300f)
        assertThat(fit(290f, 321f)).isEqualTo(252f to 300f)
    }

    @Test
    fun `an indicator inside the row keeps its span, whichever edge leads`() {
        assertThat(fit(60f, 170f)).isEqualTo(60f to 170f)
        assertThat(fit(170f, 60f)).isEqualTo(60f to 170f)
        assertThat(fit(100f, 110f)).isEqualTo(100f to 148f)
    }

    @Test
    fun `the pill sits as far from the bar's ends as from its top and bottom`() {
        assertThat(FloatingNavNames.BELOW.edgeGap).isEqualTo(4.dp)
        assertThat(FloatingNavNames.NONE.edgeGap).isEqualTo(8.dp)
        assertThat(FloatingNavNames.BESIDE_OPEN.edgeGap).isEqualTo(8.dp)
    }
}
