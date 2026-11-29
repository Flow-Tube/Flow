package io.github.aedev.flow.ui.screens.search

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchTabReselectTest {
    @Test
    fun `on results the tab opens the field with the query`() {
        assertThat(searchTabReselect(showResults = true, isTyping = false)).isEqualTo(SearchTabReselect.EDIT_QUERY)
    }

    @Test
    fun `while typing the tab brings the keyboard back`() {
        assertThat(searchTabReselect(showResults = false, isTyping = true)).isEqualTo(SearchTabReselect.SHOW_KEYBOARD)
    }

    @Test
    fun `with neither the tab scrolls to the top`() {
        assertThat(searchTabReselect(showResults = false, isTyping = false)).isEqualTo(SearchTabReselect.SCROLL_TO_TOP)
    }
}
