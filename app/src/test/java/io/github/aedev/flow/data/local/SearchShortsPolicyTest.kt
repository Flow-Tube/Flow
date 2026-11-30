package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchShortsPolicyTest {
    @Test
    fun `with Shorts on every type shows them`() {
        ContentType.entries.forEach { type ->
            assertThat(searchShowsShorts(master = true, keepChip = false, type = type)).isTrue()
            assertThat(searchShowsShorts(master = true, keepChip = true, type = type)).isTrue()
        }
    }

    @Test
    fun `with Shorts hidden and the chip kept only the Shorts type shows them`() {
        ContentType.entries.forEach { type ->
            assertThat(searchShowsShorts(master = false, keepChip = true, type = type))
                .isEqualTo(type == ContentType.SHORTS)
        }
    }

    @Test
    fun `with Shorts hidden and the chip gone no type shows them`() {
        ContentType.entries.forEach { type ->
            assertThat(searchShowsShorts(master = false, keepChip = false, type = type)).isFalse()
        }
    }
}
