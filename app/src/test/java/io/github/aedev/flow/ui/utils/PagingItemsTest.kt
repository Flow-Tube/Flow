package io.github.aedev.flow.ui.utils

import androidx.paging.compose.LazyPagingItems
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class PagingItemsTest {
    private var items = listOf("a", "b", "c")

    private val pagingItems =
        mockk<LazyPagingItems<String>> {
            every { itemCount } answers { items.size }
            every { peek(any()) } answers { items[firstArg()] }
        }

    @Test
    fun `peekOrNull returns loaded items`() {
        assertThat(pagingItems.peekOrNull(0)).isEqualTo("a")
        assertThat(pagingItems.peekOrNull(2)).isEqualTo("c")
    }

    @Test
    fun `peekOrNull is null outside the list without peeking`() {
        assertThat(pagingItems.peekOrNull(3)).isNull()
        assertThat(pagingItems.peekOrNull(-1)).isNull()
        verify(exactly = 0) { pagingItems.peek(3) }
        verify(exactly = 0) { pagingItems.peek(-1) }
    }

    @Test
    fun `an index from the count before a shrink reads null instead of throwing`() {
        val composedCount = pagingItems.itemCount
        items = listOf("a", "c")

        assertThat((0 until composedCount).map(pagingItems::peekOrNull)).containsExactly("a", "c", null).inOrder()
    }
}
