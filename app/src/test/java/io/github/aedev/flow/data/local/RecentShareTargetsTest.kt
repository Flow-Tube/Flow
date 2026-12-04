package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecentShareTargetsTest {
    @Test
    fun `a pick goes to the front once`() {
        assertThat(RecentShareTargets.after(listOf("a/.A", "b/.B", "c/.C"), "b/.B"))
            .containsExactly("b/.B", "a/.A", "c/.C")
            .inOrder()
    }

    @Test
    fun `the list keeps eight apps`() {
        val many = (1..8).map { "p$it/.A" }

        assertThat(RecentShareTargets.after(many, "new/.A")).hasSize(8)
        assertThat(RecentShareTargets.after(many, "new/.A").first()).isEqualTo("new/.A")
        assertThat(RecentShareTargets.after(many, "new/.A")).doesNotContain("p8/.A")
    }

    @Test
    fun `stored text round trips and blanks are ignored`() {
        val targets = listOf("a/.A", "b/.B")

        assertThat(RecentShareTargets.decode(RecentShareTargets.encode(targets))).isEqualTo(targets)
        assertThat(RecentShareTargets.decode(null)).isEmpty()
        assertThat(RecentShareTargets.decode("\n\na/.A\n")).containsExactly("a/.A")
    }
}
