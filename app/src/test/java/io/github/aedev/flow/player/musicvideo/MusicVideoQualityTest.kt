package io.github.aedev.flow.player.musicvideo

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MusicVideoQualityTest {
    @Test
    fun `auto keeps 720p on wi-fi and 480p on mobile data`() {
        assertThat(MusicVideoQuality.AUTO.maxHeight(onWifi = true)).isEqualTo(720)
        assertThat(MusicVideoQuality.AUTO.maxHeight(onWifi = false)).isEqualTo(480)
    }

    @Test
    fun `a chosen quality applies on every network`() {
        assertThat(MusicVideoQuality.P1080.maxHeight(onWifi = false)).isEqualTo(1080)
        assertThat(MusicVideoQuality.P360.maxHeight(onWifi = true)).isEqualTo(360)
    }

    @Test
    fun `nothing saved or an unknown value is auto`() {
        assertThat(resolveMusicVideoQuality(null)).isEqualTo(MusicVideoQuality.AUTO)
        assertThat(resolveMusicVideoQuality("P4320")).isEqualTo(MusicVideoQuality.AUTO)
        assertThat(resolveMusicVideoQuality("P720")).isEqualTo(MusicVideoQuality.P720)
    }
}
