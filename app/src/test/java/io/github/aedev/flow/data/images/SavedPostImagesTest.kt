package io.github.aedev.flow.data.images

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SavedPostImagesTest {
    private fun source(channel: String) = PostImageSource("https://yt3.ggpht.com/a", channel, "Ugkx-a_B", 2)

    @Test
    fun `the file name gives the channel back`() {
        val name = postImageBaseName(source("Some - Channel")) + ".jpg"

        assertThat(name).isEqualTo("Some - Channel - Ugkx-a_B-2.jpg")
        assertThat(channelOfPostImage(name)).isEqualTo("Some - Channel")
    }

    @Test
    fun `a channel name can not leave the folder or run past the file name limit`() {
        assertThat(postImageBaseName(source("../a/b"))).doesNotContain("/")
        assertThat(postImageBaseName(source("x".repeat(500))).length).isLessThan(120)
    }
}
