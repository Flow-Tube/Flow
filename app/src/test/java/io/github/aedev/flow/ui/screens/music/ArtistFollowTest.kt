package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistFollowTest {
    private val artist =
        ArtistDetails(name = "Artist", channelId = "UCpage", thumbnailUrl = "", subscriberCount = 0L, subscribeChannelId = "UCsubscribe")

    private fun following(vararg ids: String): SubscriptionRepository =
        mockk(relaxed = true) { every { isSubscribed(any()) } answers { flowOf(firstArg<String>() in ids) } }

    @Test
    fun `an artist is followed under its page id or its Subscribe button's channel`() =
        runTest {
            val ids = artistFollowIds("UCpage", "UCsubscribe")
            assertTrue(following("UCpage").followsAny(ids))
            assertTrue(following("UCsubscribe").followsAny(ids))
            assertFalse(following("UCother").followsAny(ids))
        }

    @Test
    fun `a page with no separate Subscribe channel has one id`() {
        assertEquals(setOf("UCpage"), artistFollowIds("UCpage", null))
        assertEquals(setOf("UCpage"), artistFollowIds("UCpage", "UCpage"))
    }

    @Test
    fun `unfollowing drops both ids and following adds the page id`() =
        runTest {
            val repository = following("UCsubscribe")
            repository.setFollowsArtist(artist, follow = false)
            coVerify { repository.unsubscribe("UCpage") }
            coVerify { repository.unsubscribe("UCsubscribe") }
            repository.setFollowsArtist(artist, follow = true)
            coVerify { repository.subscribe(match { it.channelId == "UCpage" && it.isMusic }) }
        }
}
