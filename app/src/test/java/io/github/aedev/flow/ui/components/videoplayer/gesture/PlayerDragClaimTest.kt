package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerDragClaimTest {
    private val claimPx = 24f

    @Test
    fun `a small sideways drift is not a seek`() {
        assertThat(PlayerDragClaim.horizontalClaims(Offset(11f, 2f), claimPx)).isFalse()
        assertThat(PlayerDragClaim.horizontalClaims(Offset(-23.9f, 0f), claimPx)).isFalse()
    }

    @Test
    fun `a swipe past the claim travel seeks either way`() {
        assertThat(PlayerDragClaim.horizontalClaims(Offset(24f, 0f), claimPx)).isTrue()
        assertThat(PlayerDragClaim.horizontalClaims(Offset(-40f, 6f), claimPx)).isTrue()
    }

    @Test
    fun `vertical travel does not count toward a seek`() {
        assertThat(PlayerDragClaim.horizontalClaims(Offset(10f, 60f), claimPx)).isFalse()
    }

    @Test
    fun `a hold survives a drift inside the same travel and ends past it`() {
        assertThat(PlayerDragClaim.withinSlop(Offset(11f, 0f), claimPx)).isTrue()
        assertThat(PlayerDragClaim.withinSlop(Offset(16f, 16f), claimPx)).isTrue()
        assertThat(PlayerDragClaim.withinSlop(Offset(20f, 20f), claimPx)).isFalse()
    }
}
