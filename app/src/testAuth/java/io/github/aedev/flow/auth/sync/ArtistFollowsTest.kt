package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ChannelSubscription
import org.junit.Test

class ArtistFollowsTest {
    private fun follow(
        id: String,
        music: Boolean = false,
    ) = ChannelSubscription(channelId = id, channelName = id, channelThumbnail = "", subscribedAt = 1L, isMusic = music)

    @Test
    fun `a followed YouTube Music artist moves from video to music subscriptions, keeping the rest of the follow`() {
        val moved =
            artistsUnderVideos(
                listOf(follow("UCartist"), follow("UCcreator"), follow("UCmusic", music = true)),
                setOf("UCartist", "UCmusic"),
            )

        assertThat(moved).containsExactly(follow("UCartist", music = true))
    }
}
