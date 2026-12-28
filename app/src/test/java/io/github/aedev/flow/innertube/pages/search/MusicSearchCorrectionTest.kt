package io.github.aedev.flow.innertube.pages.search

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.YouTube.SearchFilter
import io.github.aedev.flow.innertube.pages.InnerTubeJson
import io.github.aedev.flow.innertube.pages.InnerTubeJson.itemSection
import io.github.aedev.flow.innertube.pages.SearchSummaryPage
import org.junit.Test

class MusicSearchCorrectionTest {
    private val corrected =
        itemSection(
            """{"showingResultsForRenderer":{
            |"correctedQuery":{"runs":[{"text":"blinding","italics":true},{"text":" weekend"}]},
            |"correctedQueryEndpoint":{"searchEndpoint":{"query":"blinding weekend"}},
            |"originalQueryEndpoint":{"searchEndpoint":{"query":"blindng weekend","params":"QgIIAQ%3D%3D"}}}}
            """.trimMargin(),
        )

    @Test
    fun `a corrected search says what it searched for and what was typed`() {
        val correction = SearchSummaryPage.fromSearchResponse(InnerTubeJson.search(listOf(corrected))).correction

        assertThat(correction?.kind).isEqualTo(SearchCorrection.Kind.SHOWING_RESULTS_FOR)
        assertThat(correction?.correctedQuery).isEqualTo("blinding weekend")
        assertThat(correction?.originalQuery).isEqualTo("blindng weekend")
    }

    @Test
    fun `an exact search sends what YouTube's own link does, and adds it to a filter`() {
        assertThat(exactMusicSearchParams()).isEqualTo("QgIIAQ%3D%3D")
        assertThat(exactMusicSearchParams(SearchFilter.FILTER_SONG)).isEqualTo("EgWKAQIIAWoKEAkQBRAKEAMQBEICCAE%3D")
    }
}
