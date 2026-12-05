package io.github.aedev.flow.data.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.channel.ChannelTabContent
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SubscriptionLengthTopUpTest {
    @Test
    fun `a channel with an upload missing its length reads its Videos tab`() {
        val reads = lengthTopUpReads(listOf(row("a", "UC1"), row("b", "UC2", duration = 60)), emptyMap(), NOW, RETRY_MS)

        assertThat(reads.map { it.owner.id to it.tab }).containsExactly("UC1" to ChannelTabKind.Videos)
    }

    @Test
    fun `a past stream missing its length reads the Live tab`() {
        val reads = lengthTopUpReads(listOf(row("a", "UC1").copy(uploadDate = "Streamed 2 hours ago")), emptyMap(), NOW, RETRY_MS)

        assertThat(reads.map { it.tab }).containsExactly(ChannelTabKind.Live)
    }

    @Test
    fun `shorts, live and upcoming rows ask for nothing`() {
        val rows =
            listOf(
                row("s", "UC1").copy(isShort = true),
                row("l", "UC2").copy(isLive = true),
                row("u", "UC3").copy(isUpcoming = true),
            )

        assertThat(lengthTopUpReads(rows, emptyMap(), NOW, RETRY_MS)).isEmpty()
    }

    @Test
    fun `a channel asked within the half hour waits`() {
        val rows = listOf(row("a", "UC1"))

        assertThat(lengthTopUpReads(rows, mapOf("UC1" to NOW - 60_000L), NOW, RETRY_MS)).isEmpty()
        assertThat(lengthTopUpReads(rows, mapOf("UC1" to NOW - RETRY_MS), NOW, RETRY_MS)).hasSize(1)
    }

    @Test
    fun `a missing length older than one page reaches asks for nothing`() {
        val rows = (1..3).map { row("v$it", "UC1", duration = 60, timestamp = NOW - it) } + row("old", "UC1", timestamp = NOW - 100)

        assertThat(lengthTopUpReads(rows, emptyMap(), NOW, RETRY_MS, perChannel = 3)).isEmpty()
    }

    @Test
    fun `the channel with the newest missing length goes first`() {
        val rows = listOf(row("a", "UCold", timestamp = NOW - 5_000), row("b", "UCnew", timestamp = NOW - 10))

        assertThat(lengthTopUpReads(rows, emptyMap(), NOW, RETRY_MS).map { it.owner.id }).containsExactly("UCnew", "UCold").inOrder()
    }

    @Test
    fun `one refresh reads each due tab once and the next one within the half hour reads none`() =
        runBlocking {
            val asked = AtomicInteger()
            val client =
                ChannelUploadsClient(
                    landing = { error("unused") },
                    tab = { _, _, owner, kind ->
                        asked.incrementAndGet()
                        Result.success(ChannelTabContent(kind, items = listOf(FeedItem.VideoItem(row("a", owner.id, duration = 754)))))
                    },
                    continuation = { _, _, _ -> error("unused") },
                )
            val topUp = SubscriptionLengthTopUp(client)

            val first = topUp.read(listOf(row("a", "UC1")), now = NOW)
            val second = topUp.read(listOf(row("a", "UC1")), now = NOW + 60_000L)

            assertThat(first.single().duration).isEqualTo(754)
            assertThat(second).isEmpty()
            assertThat(asked.get()).isEqualTo(1)
        }

    @Test
    fun `a channel whose Videos tab left a row without a length reads its Live tab next`() {
        val rows = listOf(row("broadcast", "UC1"), row("upload", "UC1"), row("done", "UC2"))
        val reads = lengthTopUpReads(rows, emptyMap(), NOW, RETRY_MS)

        val followUps = liveTabFollowUps(rows, reads, found = setOf("upload", "done"))

        assertThat(followUps.map { it.owner.id to it.tab }).containsExactly("UC1" to ChannelTabKind.Live)
    }

    @Test
    fun `no Live follow-up when the Videos tab filled every row or the Live tab was already read`() {
        val rows = listOf(row("a", "UC1"), row("b", "UC2").copy(uploadDate = "Streamed 2 hours ago"))
        val reads = lengthTopUpReads(rows, emptyMap(), NOW, RETRY_MS)

        assertThat(liveTabFollowUps(rows, reads, found = setOf("a"))).isEmpty()
    }

    @Test
    fun `a past broadcast missing from the Videos tab gets its length from the Live tab`() =
        runBlocking {
            val asked = mutableListOf<ChannelTabKind>()
            val client =
                ChannelUploadsClient(
                    landing = { error("unused") },
                    tab = { _, _, owner, kind ->
                        synchronized(asked) { asked += kind }
                        val items =
                            if (kind == ChannelTabKind.Live) {
                                listOf(FeedItem.VideoItem(row("broadcast", owner.id, duration = 5400)))
                            } else {
                                emptyList()
                            }
                        Result.success(ChannelTabContent(kind, items = items))
                    },
                    continuation = { _, _, _ -> error("unused") },
                )

            val found = SubscriptionLengthTopUp(client).read(listOf(row("broadcast", "UC1")), now = NOW)

            assertThat(found.single().duration).isEqualTo(5400)
            assertThat(asked).containsExactly(ChannelTabKind.Videos, ChannelTabKind.Live).inOrder()
        }

    private fun row(
        id: String,
        channelId: String,
        duration: Int = 0,
        timestamp: Long = NOW - 1_000L,
    ) = Video(
        id = id,
        title = "Video $id",
        channelName = "Channel",
        channelId = channelId,
        thumbnailUrl = "",
        duration = duration,
        viewCount = 0,
        uploadDate = "1 hour ago",
        timestamp = timestamp,
    )

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val RETRY_MS = 30L * 60L * 1000L
    }
}
