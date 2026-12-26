package io.github.aedev.flow.ui.components.shared.quickactions

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaDetailsTitleTest {
    @Test
    fun `the title the menu opened with wins over the translated watch page (#2676)`() {
        assertThat(detailsTitle("Stray kids have the coldest music videos", "Stray Kids tiene los videos musicales"))
            .isEqualTo("Stray kids have the coldest music videos")
    }

    @Test
    fun `a menu opened before its title is known takes the watch page's`() {
        assertThat(detailsTitle("", "Shared video")).isEqualTo("Shared video")
        assertThat(detailsTitle(" ", "Shared video")).isEqualTo("Shared video")
    }

    @Test
    fun `no title anywhere leaves the row out`() {
        assertThat(detailsTitle("", null)).isNull()
    }
}
