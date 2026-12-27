package io.github.aedev.flow.ui.components.videoplayer.motion

import androidx.compose.animation.core.SpringSpec
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerSheetSpeed
import io.github.aedev.flow.ui.components.musicplayer.motion.FAST_SHEET_STIFFNESS_SCALE
import io.github.aedev.flow.ui.components.musicplayer.motion.musicSheetDefaultSpring
import io.github.aedev.flow.ui.components.musicplayer.motion.musicSheetSettleSpring
import org.junit.Test

class PlayerSheetSpeedSpecsTest {
    @Test
    fun `standard keeps today's video springs`() {
        assertThat(playerOpenSpec(PlayerSheetSpeed.STANDARD)).isSameInstanceAs(playerOpenSpringSpec)
        assertThat(playerCollapseSpec(PlayerSheetSpeed.STANDARD)).isSameInstanceAs(playerCollapseSpringSpec)
    }

    @Test
    fun `fast video springs are stiffer and keep their damping`() {
        val standardOpen = playerOpenSpec(PlayerSheetSpeed.STANDARD) as SpringSpec<Float>
        val fastOpen = playerOpenSpec(PlayerSheetSpeed.FAST) as SpringSpec<Float>
        val standardCollapse = playerCollapseSpec(PlayerSheetSpeed.STANDARD) as SpringSpec<Float>
        val fastCollapse = playerCollapseSpec(PlayerSheetSpeed.FAST) as SpringSpec<Float>

        assertThat(fastOpen.stiffness).isGreaterThan(standardOpen.stiffness)
        assertThat(fastOpen.dampingRatio).isEqualTo(standardOpen.dampingRatio)
        assertThat(fastCollapse.stiffness).isGreaterThan(standardCollapse.stiffness)
        assertThat(fastCollapse.dampingRatio).isEqualTo(1f)
    }

    @Test
    fun `fast music springs scale stiffness and keep damping`() {
        val standard = musicSheetDefaultSpring(PlayerSheetSpeed.STANDARD)
        val fast = musicSheetDefaultSpring(PlayerSheetSpeed.FAST)
        assertThat(fast.stiffness).isEqualTo(standard.stiffness * FAST_SHEET_STIFFNESS_SCALE)
        assertThat(fast.dampingRatio).isEqualTo(standard.dampingRatio)

        val standardSettle = musicSheetSettleSpring(0.7f, PlayerSheetSpeed.STANDARD)
        val fastSettle = musicSheetSettleSpring(0.7f, PlayerSheetSpeed.FAST)
        assertThat(fastSettle.stiffness).isEqualTo(standardSettle.stiffness * FAST_SHEET_STIFFNESS_SCALE)
        assertThat(fastSettle.dampingRatio).isEqualTo(0.7f)
    }
}
