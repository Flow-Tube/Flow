package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PremiereRemindersTest {
    @Test
    fun `the parameters are the ones YouTube's own button sends`() {
        assertThat(reminderParams("xTBW50s9SxM")).isEqualTo("Cgt4VEJXNTBzOVN4TTIECAAQAA==")
    }
}
