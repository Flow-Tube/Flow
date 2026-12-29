package io.github.aedev.flow.innertube.pages.renderer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LockupDateAndViewsTest {
    private val now = 1_700_000_000_000L
    private val dayMs = 86_400_000L

    @Test
    fun `a localized row puts the views first and the age second`() {
        val parts = lockupDateAndViews(listOf("1,2 M de visualizaciones", "hace 3 semanas"), hl = "es", now = now)

        assertThat(parts.viewsText).isEqualTo("1,2 M de visualizaciones")
        assertThat(parts.uploadText).isEqualTo("hace 3 semanas")
        assertThat(parts.uploadTimestamp).isEqualTo(now - 21 * dayMs)
    }

    @Test
    fun `an english row still reads by its words`() {
        val parts = lockupDateAndViews(listOf("603K views", "Streamed 2 months ago"), hl = "en", now = now)

        assertThat(parts.viewsText).isEqualTo("603K views")
        assertThat(parts.uploadText).isEqualTo("Streamed 2 months ago")
        assertThat(parts.uploadTimestamp).isEqualTo(now - 60 * dayMs)
    }

    @Test
    fun `a lone scheduled start stays the date row`() {
        val parts = lockupDateAndViews(listOf("12 waiting", "Premieres 10/12/26, 6:00 PM"), hl = "en", now = now)

        assertThat(parts.viewsText).isNull()
        assertThat(parts.uploadText).isEqualTo("Premieres 10/12/26, 6:00 PM")
        assertThat(parts.uploadTimestamp).isNull()
    }

    @Test
    fun `an unread localized row falls back to position`() {
        val parts = lockupDateAndViews(listOf("12 esperando", "Se estrena el 12/10/26, 18:00"), hl = "es", now = now)

        assertThat(parts.viewsText).isEqualTo("12 esperando")
        assertThat(parts.uploadText).isEqualTo("Se estrena el 12/10/26, 18:00")
        assertThat(parts.uploadTimestamp).isNull()
    }

    @Test
    fun `a row with only an age has no view count`() {
        val parts = lockupDateAndViews(listOf("hace 2 días"), hl = "es", now = now)

        assertThat(parts.viewsText).isNull()
        assertThat(parts.uploadText).isEqualTo("hace 2 días")
    }

    @Test
    fun `a whole number of millions in Spanish is a view count, not months`() {
        val parts = lockupDateAndViews(listOf("77\u00A0M de visualizaciones", "hace 2 meses"), hl = "es", now = now)

        assertThat(parts.viewsText).isEqualTo("77\u00A0M de visualizaciones")
        assertThat(parts.uploadText).isEqualTo("hace 2 meses")
        assertThat(parts.uploadTimestamp).isEqualTo(now - 60 * dayMs)
    }

    @Test
    fun `a collaboration's names are not a view count in any language`() {
        listOf(
            Triple("es", "League of Legends y 2 más", listOf("6,4 M de visualizaciones", "hace 2 meses")),
            Triple("de", "League of Legends und 2 weitere", listOf("192.118 Aufrufe", "vor 2 Monaten")),
            Triple("ja", "League of Legends、他 2 チャンネル", listOf("53万回視聴", "2 か月前")),
            Triple("ar", "League of Legends و2 من المتعاونين الآخرين", listOf("536 ألف مشاهدة", "قبل شهرين")),
        ).forEach { (hl, names, stats) ->
            val parts = lockupDateAndViews(statParts(listOf(listOf(names), stats), "League of Legends"), hl, now)

            assertThat(parts.viewsText).isEqualTo(stats[0])
            assertThat(parts.uploadText).isEqualTo(stats[1])
        }
    }

    @Test
    fun `a collaboration that is live keeps its viewers`() {
        val rows = listOf(listOf("League of Legends y 2 más"), listOf("83 usuarios"))

        assertThat(statParts(rows, "League of Legends")).containsExactly("83 usuarios")
    }

    @Test
    fun `rows without names are kept whole`() {
        assertThat(statParts(listOf(listOf("83 watching")), "Owner")).containsExactly("83 watching")
        assertThat(statParts(listOf(listOf("12 esperando"), listOf("Se estrena el 12/10/26")), "Owner"))
            .containsExactly("12 esperando", "Se estrena el 12/10/26")
            .inOrder()
    }
}
