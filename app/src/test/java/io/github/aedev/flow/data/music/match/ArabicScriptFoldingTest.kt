package io.github.aedev.flow.data.music.match

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArabicScriptFoldingTest {
    @Test
    fun `persian and pashto letters match their arabic spelling`() {
        assertThat(SongMatching.sameTitle("کی", "كي")).isTrue()
        assertThat(SongMatching.sameTitle("ګلونه", "گلونه")).isTrue()
        assertThat(SongMatching.sameTitle("مینه", "مىنه")).isTrue()
    }

    @Test
    fun `vowel marks, tatweel and the zero-width non-joiner do not split a word`() {
        assertThat(ArabicScriptFolding.fold("مَحَبَّة")).isEqualTo("محبه")
        assertThat(ArabicScriptFolding.fold("ســلام")).isEqualTo("سلام")
        assertThat(ArabicScriptFolding.fold("می‌خواهم")).isEqualTo("ميخواهم")
    }

    @Test
    fun `hamza seats and eastern digits fold`() {
        assertThat(ArabicScriptFolding.fold("أإآ")).isEqualTo("ااا")
        assertThat(ArabicScriptFolding.fold("۱۲٣")).isEqualTo("123")
    }

    @Test
    fun `presentation forms read as letters`() {
        assertThat(ArabicScriptFolding.fold("ﺳﻼﻡ")).isEqualTo("سلام")
    }

    @Test
    fun `text without arabic script is left alone`() {
        assertThat(ArabicScriptFolding.fold("Café ٣")).isEqualTo("Café 3")
        assertThat(ArabicScriptFolding.fold("Café")).isEqualTo("Café")
    }
}
