package io.github.aedev.flow.sync2

import io.github.aedev.flow.sync2.service.syncAtStart
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncAtStartTest {
    @Test
    fun the_start_syncs_only_a_profile_catching_up_after_a_sync_that_finished() {
        val table =
            mapOf(
                (true to false) to true,
                (true to true) to false,
                (false to false) to false,
                (false to true) to false,
            )
        table.forEach { (given, expected) ->
            val (catchingUp, lastUnfinished) = given
            assertEquals("catchingUp=$catchingUp lastUnfinished=$lastUnfinished", expected, syncAtStart(catchingUp, lastUnfinished))
        }
    }
}
