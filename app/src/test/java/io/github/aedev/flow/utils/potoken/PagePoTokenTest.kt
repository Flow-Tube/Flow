package io.github.aedev.flow.utils.potoken

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PagePoTokenTest {
    @Test
    fun `web and mobile web each have their own page minter`() {
        val web = PagePoToken.forClient("WEB")
        val mweb = PagePoToken.forClient("MWEB")

        assertThat(web).isNotNull()
        assertThat(mweb).isNotNull()
        assertThat(web).isNotSameInstanceAs(mweb)
    }

    @Test
    fun `a client no home page is served as has none`() {
        assertThat(PagePoToken.forClient("ANDROID_VR")).isNull()
    }
}
