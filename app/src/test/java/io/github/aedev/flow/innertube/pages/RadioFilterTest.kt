package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class RadioFilterTest {
    private fun chip(
        label: String,
        command: String,
        selected: Boolean = false,
    ) = """{"chipCloudChipRenderer":{"text":{"runs":[{"text":"$label"}]},"isSelected":$selected,"navigationEndpoint":{$command}}}"""

    private fun station(
        playlistId: String,
        params: String,
    ) = """"queueUpdateCommand":{"fetchContentsCommand":{"watchEndpoint":{"playlistId":"$playlistId","params":"$params"}}}"""

    @Test
    fun `each filter keeps its station, and Save is not a filter`() {
        val chips =
            listOf(
                chip("Save", """"saveQueueToPlaylistCommand":{}"""),
                chip("All", station("RDAMVMsong", "a"), selected = true),
                chip("Popular", station("RDATpYvsong", "b")),
                """{"somethingNew":{}}""",
            )

        val filters = radioFilters(Json.parseToJsonElement("""{"chipCloudRenderer":{"chips":[${chips.joinToString(",")}]}}"""))

        assertThat(filters)
            .containsExactly(
                RadioFilter("All", "RDAMVMsong", "a", selected = true),
                RadioFilter("Popular", "RDATpYvsong", "b"),
            ).inOrder()
    }

    @Test
    fun `a station without filters has none`() {
        assertThat(radioFilters(null)).isEmpty()
        assertThat(radioFilters(Json.parseToJsonElement("[]"))).isEmpty()
    }
}
