package io.github.aedev.flow.player.error

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.player.error.UnreachableStreamPolicy.Decision
import org.junit.Test

class UnreachableStreamPolicyTest {
    private val policy = UnreachableStreamPolicy()

    @Test
    fun `playback that moved on starts the count over`() {
        policy.onUnreachable("a", 60_000L)
        policy.onUnreachable("a", 60_000L)

        assertThat(policy.onUnreachable("a", 75_000L)).isEqualTo(Decision.RELOAD)
    }

    @Test
    fun `a second or two played from the buffer does not`() {
        policy.onUnreachable("a", 60_000L)

        assertThat(policy.onUnreachable("a", 62_000L)).isEqualTo(Decision.FRESH_LINKS)
        assertThat(policy.onUnreachable("a", 63_000L)).isEqualTo(Decision.GIVE_UP)
    }

    @Test
    fun `another video has its own count`() {
        repeat(3) { policy.onUnreachable("a", 0L) }

        assertThat(policy.onUnreachable("b", 0L)).isEqualTo(Decision.RELOAD)
        assertThat(policy.hasGivenUpOn("a")).isFalse()
        assertThat(policy.hasGivenUpOn("b")).isFalse()
    }
}
