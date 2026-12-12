package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AccountLibraryMergeTest {
    @Test
    fun `Flow's own items come first and the account adds only what Flow lacks`() {
        assertThat(listOf("a", "b").withAccountItems(listOf("c", "b", "d")) { it }).containsExactly("a", "b", "c", "d").inOrder()
        assertThat(listOf("a").withAccountItems(emptyList()) { it }).containsExactly("a")
    }
}
