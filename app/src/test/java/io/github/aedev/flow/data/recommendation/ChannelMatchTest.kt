package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.HiddenContent
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.VideoCollaborator
import org.junit.Test

class ChannelMatchTest {
    private fun video(
        channelId: String,
        vararg guests: String,
    ) = Video(
        id = "v-$channelId",
        title = "Title",
        channelName = "Lead and Guest",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 60,
        viewCount = 0,
        uploadDate = "",
        collaborators = listOf(VideoCollaborator("Lead", channelId)) + guests.map { VideoCollaborator(it, it) },
    )

    @Test
    fun `a blocked guest hides the collaboration, a blocked lead still hides it`() {
        val collab = video("UClead", "UCguest")

        assertThat(collab.featuresAnyChannel(setOf("UCguest"))).isTrue()
        assertThat(collab.featuresAnyChannel(setOf("UClead"))).isTrue()
        assertThat(collab.featuresAnyChannel(setOf("UCother"))).isFalse()
        assertThat(collab.featuresAnyChannel(emptySet())).isFalse()
    }

    @Test
    fun `blank ids never match`() {
        assertThat(video("", "").featuresAnyChannel(setOf(""))).isFalse()
    }

    @Test
    fun `feed exclusions and the session's hidden content both hide a blocked guest`() {
        val collab = video("UClead", "UCguest")

        assertThat(FeedExclusions(blockedChannelIds = setOf("UCguest")).hides(collab)).isTrue()
        assertThat(HiddenContent(channelIds = setOf("UCguest")).hides(collab)).isTrue()
        assertThat(FeedExclusions(blockedChannelIds = setOf("UCother")).hides(collab)).isFalse()
    }
}
