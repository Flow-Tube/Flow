package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class SongCreditTest {
    private fun dialog(body: String) =
        Json
            .parseToJsonElement(
                """{"onResponseReceivedActions":[{"openPopupAction":{"popup":{"dismissableDialogRenderer":{"title":"Song credits"$body}}}}]}""",
            ).jsonObject

    private fun section(
        role: String,
        subtitle: String,
    ) = """{"dismissableDialogContentSectionRenderer":{"title":{"runs":[{"text":"$role"}]}$subtitle}}"""

    @Test
    fun `each role keeps its names, one per line`() {
        val names = ""","subtitle":{"runs":[{"text":"Ada \"Bee\" Cole"},{"text":"\n"},{"text":"Dan Eve"}]}"""

        assertThat(songCredits(dialog(""","sections":[${section("Written by", names)}]""")))
            .containsExactly(SongCredit("Written by", listOf("Ada \"Bee\" Cole", "Dan Eve")))
    }

    @Test
    fun `a music video's dialog lists no one, and a role without names is dropped`() {
        assertThat(songCredits(dialog(""))).isEmpty()
        assertThat(songCredits(dialog(""","sections":[${section("Produced by", "")}]"""))).isEmpty()
    }
}
