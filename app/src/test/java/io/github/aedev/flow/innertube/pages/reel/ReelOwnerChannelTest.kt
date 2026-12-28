package io.github.aedev.flow.innertube.pages.reel

import io.github.aedev.flow.data.model.toShortVideo
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder
import java.util.Base64

/** A found reel says whose it is only inside its watch params; without that the engine takes a whole search for one channel. */
class ReelOwnerChannelTest {
    private val owner = "UCabcdefghijklmnopqrstuv"

    private fun token(channel: String): ByteArray =
        ProtobufWriter.encode {
            writeVarint(1, 1L)
            writeVarint(6, 1L)
            writeString(23, channel)
        }

    @Test
    fun `the owner is read from a percent-encoded token`() {
        val params = URLEncoder.encode(Base64.getEncoder().encodeToString(token(owner)), "UTF-8")

        assertEquals(owner, ReelParams.ownerChannelId(params))
    }

    @Test
    fun `the owner is read from an unpadded url-safe token`() {
        assertEquals(owner, ReelParams.ownerChannelId(Base64.getUrlEncoder().withoutPadding().encodeToString(token(owner))))
    }

    @Test
    fun `a token without a channel gives none`() {
        assertNull(ReelParams.ownerChannelId(null))
        assertNull(ReelParams.ownerChannelId(""))
        assertNull(ReelParams.ownerChannelId("not a token"))
        assertNull(ReelParams.ownerChannelId(ReelParams.SEARCH_SHORTS_FILTER))
        assertNull(ReelParams.ownerChannelId(Base64.getEncoder().encodeToString(token("somebody"))))
    }

    @Test
    fun `every reel of a real Shorts search has its channel`() {
        val reels = ReelFixture(ReelFixture.SEARCH_SHORTS_FILTER).toReelLockups()

        assertTrue(reels.isNotEmpty())
        reels.forEach { reel -> assertEquals(reel.id, reel.channelId, reel.toShortVideo().channelId.ifBlank { null }) }
        assertTrue("${reels.count { it.channelId == null }} without a channel", reels.none { it.channelId == null })
    }

    @Test
    fun `every reel of a channel's own tab belongs to that channel`() {
        val reels = ReelFixture(ReelFixture.CHANNEL_SHORTS).toReelLockups()

        assertEquals(1, reels.map { it.channelId }.distinct().size)
        assertTrue(reels.none { it.channelId == null })
    }
}
