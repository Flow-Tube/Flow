package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.StreamClient
import io.github.aedev.flow.innertube.models.YouTubeClient
import org.junit.Test

class ClientLadderTest {
    @Test
    fun `automatic and visionOS add no step, so the ladder runs exactly as before`() {
        for (sabrPlayable in listOf(true, false)) {
            assertThat(preferredStep(StreamClient.AUTOMATIC, sabrPlayable)).isNull()
            assertThat(preferredStep(StreamClient.VISIONOS, sabrPlayable)).isNull()
        }
    }

    @Test
    fun `automatic keeps the built-in SABR order`() {
        assertThat(sabrClientOrder(StreamClient.AUTOMATIC)).containsExactly(YouTubeClient.MWEB, YouTubeClient.WEB).inOrder()
        assertThat(sabrClientOrder(StreamClient.MOBILE_WEB)).containsExactly(YouTubeClient.MWEB, YouTubeClient.WEB).inOrder()
    }

    @Test
    fun `choosing web puts it first in the SABR order too`() {
        assertThat(sabrClientOrder(StreamClient.WEB)).containsExactly(YouTubeClient.WEB, YouTubeClient.MWEB).inOrder()
    }

    @Test
    fun `the web clients lead only for a caller that can play SABR`() {
        assertThat(preferredStep(StreamClient.MOBILE_WEB, sabrPlayable = true)).isEqualTo(PreferredStep.Sabr(YouTubeClient.MWEB))
        assertThat(preferredStep(StreamClient.WEB, sabrPlayable = true)).isEqualTo(PreferredStep.Sabr(YouTubeClient.WEB))
        assertThat(preferredStep(StreamClient.MOBILE_WEB, sabrPlayable = false)).isNull()
        assertThat(preferredStep(StreamClient.WEB, sabrPlayable = false)).isNull()
    }

    @Test
    fun `direct and TV choices lead for every caller`() {
        for (sabrPlayable in listOf(true, false)) {
            assertThat(preferredStep(StreamClient.VISIONOS_EXPERIMENTAL, sabrPlayable))
                .isEqualTo(PreferredStep.Direct(listOf(YouTubeClient.VISIONOS_1_06)))
            assertThat(preferredStep(StreamClient.TV_SIMPLY, sabrPlayable))
                .isEqualTo(PreferredStep.Direct(listOf(YouTubeClient.TVHTML5_SIMPLY)))
            assertThat(preferredStep(StreamClient.ANDROID_VR, sabrPlayable)).isEqualTo(PreferredStep.Direct(ANDROID_VR_CLIENTS))
            assertThat(preferredStep(StreamClient.TV, sabrPlayable)).isEqualTo(PreferredStep.Tv)
        }
    }

    @Test
    fun `the Android VR fallback keeps its built-in order`() {
        assertThat(ANDROID_VR_CLIENTS)
            .containsExactly(
                YouTubeClient.ANDROID_VR_1_65_10,
                YouTubeClient.ANDROID_VR_1_61_48,
                YouTubeClient.ANDROID_VR_NO_AUTH,
                YouTubeClient.ANDROID_VR_1_43_32,
            ).inOrder()
    }

    @Test
    fun `a stored key reads back as its choice, and anything unknown as automatic`() {
        for (client in StreamClient.entries) assertThat(StreamClient.fromKey(client.key)).isEqualTo(client)
        assertThat(StreamClient.fromKey(null)).isEqualTo(StreamClient.AUTOMATIC)
        assertThat(StreamClient.fromKey("gone")).isEqualTo(StreamClient.AUTOMATIC)
    }
}
