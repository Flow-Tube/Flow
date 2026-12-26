package io.github.aedev.flow.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MusicSessionSlotTest {
    private val records = mutableListOf<String>()
    private val slot = MusicSessionSlot { phase, detail -> records += "$phase: $detail" }

    @Test
    fun `a session released by its service leaves nothing to take over`() {
        val session = Any()
        var released = 0
        slot.hold(session) { released++ }

        slot.clear(session)

        assertThat(slot.takeOver()).isFalse()
        assertThat(released).isEqualTo(0)
        assertThat(records).isEmpty()
    }

    @Test
    fun `a leftover session is released once and recorded`() {
        var released = 0
        slot.hold(Any()) { released++ }

        assertThat(slot.takeOver()).isTrue()
        assertThat(slot.takeOver()).isFalse()

        assertThat(released).isEqualTo(1)
        assertThat(records).containsExactly("music-service: released a leftover session")
    }

    @Test
    fun `an older service clearing late keeps the newer session held`() {
        val old = Any()
        var newReleased = 0
        slot.hold(old) {}
        slot.takeOver()
        slot.hold(Any()) { newReleased++ }

        slot.clear(old)

        assertThat(slot.takeOver()).isTrue()
        assertThat(newReleased).isEqualTo(1)
    }

    @Test
    fun `a failing release still frees the slot`() {
        slot.hold(Any()) { error("player already gone") }

        assertThat(slot.takeOver()).isTrue()
        assertThat(slot.takeOver()).isFalse()
    }
}
