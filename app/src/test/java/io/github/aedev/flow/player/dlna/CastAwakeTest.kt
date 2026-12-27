package io.github.aedev.flow.player.dlna

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CastAwakeTest {
    @Test
    fun `a playing renderer keeps the phone awake`() {
        assertThat(CastAwake.staysAwake(attached = true, playing = true, loading = false)).isTrue()
    }

    @Test
    fun `loading the next song keeps the phone awake`() {
        assertThat(CastAwake.staysAwake(attached = true, playing = false, loading = true)).isTrue()
    }

    @Test
    fun `a paused or ended renderer lets the phone sleep`() {
        assertThat(CastAwake.staysAwake(attached = true, playing = false, loading = false)).isFalse()
    }

    @Test
    fun `no renderer means no lock`() {
        assertThat(CastAwake.staysAwake(attached = false, playing = true, loading = true)).isFalse()
    }
}
