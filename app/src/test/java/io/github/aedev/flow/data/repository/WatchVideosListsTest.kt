package io.github.aedev.flow.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WatchVideosListsTest {
    @Test
    fun `the redirect names the list, with or without its host`() {
        assertThat(listIdOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=TLGGaAgMf8rsP_kxNDEyMjAyNg"))
            .isEqualTo("TLGGaAgMf8rsP_kxNDEyMjAyNg")
        assertThat(listIdOf("/watch?v=dQw4w9WgXcQ&list=TLGGaAgMf8rsP_kxNDEyMjAyNg")).isEqualTo("TLGGaAgMf8rsP_kxNDEyMjAyNg")
    }

    @Test
    fun `a redirect anywhere else names no list`() {
        assertThat(listIdOf("https://consent.youtube.com/m?continue=x")).isNull()
        assertThat(listIdOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ")).isNull()
    }
}
