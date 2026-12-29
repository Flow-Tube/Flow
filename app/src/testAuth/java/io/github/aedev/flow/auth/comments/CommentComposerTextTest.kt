package io.github.aedev.flow.auth.comments

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CommentComposerTextTest {
    @Test
    fun `a timestamp reads as YouTube links it`() {
        assertThat(commentTimestamp(12_400)).isEqualTo("0:12")
        assertThat(commentTimestamp(605_000)).isEqualTo("10:05")
        assertThat(commentTimestamp(3_725_000)).isEqualTo("1:02:05")
    }

    @Test
    fun `an insert goes at the cursor, spaced from the words around it`() {
        val typed = TextFieldValue("love this part", TextRange(4))

        val after = typed.inserting("0:12")

        assertThat(after.text).isEqualTo("love 0:12 this part")
        assertThat(after.selection).isEqualTo(TextRange(9))
        assertThat(TextFieldValue().inserting("😂").text).isEqualTo("😂 ")
    }
}
