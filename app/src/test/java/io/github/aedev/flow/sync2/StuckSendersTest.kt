package io.github.aedev.flow.sync2

import io.github.aedev.flow.sync2.service.StuckSenders
import org.junit.Assert.assertEquals
import org.junit.Test

class StuckSendersTest {
    @Test
    fun a_sender_shows_after_three_syncs_stuck_on_the_same_object() {
        val stuck = StuckSenders()
        assertEquals(emptySet<String>(), stuck.note(mapOf("desk" to 7)))
        assertEquals(emptySet<String>(), stuck.note(mapOf("desk" to 7)))
        assertEquals(setOf("desk"), stuck.note(mapOf("desk" to 7)))
    }

    @Test
    fun reading_past_it_or_stopping_at_another_object_starts_the_count_again() {
        val stuck = StuckSenders()
        repeat(3) { stuck.note(mapOf("desk" to 7)) }
        assertEquals(emptySet<String>(), stuck.note(mapOf("desk" to 9)))
        stuck.note(mapOf("desk" to 9))
        assertEquals(emptySet<String>(), stuck.note(emptyMap()))
        assertEquals(emptySet<String>(), stuck.note(mapOf("desk" to 9)))
    }
}
