package io.github.aedev.flow.data.video

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.queue.QueueSourceSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RecentVideoQueuesTest {
    private val root = Files.createTempDirectory("queues").toFile()
    private var historyOff = false

    // A new instance each time, as after the app was closed.
    private fun queues() = RecentVideoQueues(folder = { File(root, "recent") }, savingBlocked = { historyOff })

    private fun video(id: String) =
        Video(
            id = id,
            title = "Title $id",
            channelName = "Channel",
            channelId = "UC1",
            thumbnailUrl = "https://i.ytimg.com/$id.jpg",
            duration = 61,
            viewCount = 0,
            uploadDate = "",
            timestamp = 0,
        )

    private fun videos(vararg ids: String) = ids.map(::video)

    private suspend fun play(
        queue: List<Video>,
        index: Int,
        title: String?,
        source: QueueSourceSpec? = null,
    ) = queues().onPlaying(queue[index], queue, index, title, source)

    private suspend fun playAlone(id: String) = queues().onPlaying(video(id), emptyList(), -1, null, null)

    private val SavedVideoQueue.ids get() = videos.map { it.id }

    private fun SavedVideoQueue?.assertIs(
        ids: List<String>,
        index: Int,
        source: QueueSourceSpec?,
    ) {
        checkNotNull(this)
        assertThat(this.ids).isEqualTo(ids)
        assertThat(this.index).isEqualTo(index)
        assertThat(title).isEqualTo("Weekend builds")
        assertThat(this.source).isEqualTo(source)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `the restored videos keep their upload date and views`() =
        runTest {
            val dated =
                video("a").copy(
                    viewCount = 131_000,
                    uploadDate = "7 years ago",
                    timestamp = 1_562_000_000_000,
                    timestampIsExact = true,
                )
            play(listOf(dated, video("b")), 0, "Weekend builds")

            assertThat(queues().find("a")?.videos).isEqualTo(listOf(dated, video("b")))
        }

    @Test
    fun `a list kept without dates shows none instead of the current time`() {
        val old = """{"items":[{"id":"a","title":"A","channelName":"C","channelId":"UC1","thumbnailUrl":"","duration":61}],"index":0}"""

        val stored = Json.decodeFromString<StoredQueue>(old)
        val video = stored.toSavedQueue().videos.single()

        assertThat(video.uploadDate).isEmpty()
        assertThat(video.timestamp).isEqualTo(0)
    }

    @Test
    fun `a video played from a playlist brings the playlist back at its own place`() =
        runTest {
            val list = videos("a", "b", "c")
            val source = QueueSourceSpec.PlaylistPages("PL1", "NEXT")
            play(list, 0, "Weekend builds", source)
            play(list, 1, "Weekend builds", source)

            queues().find("a").assertIs(listOf("a", "b", "c"), 0, source)
            queues().find("b").assertIs(listOf("a", "b", "c"), 1, source)
            assertThat(queues().find("c")).isNull()
        }

    @Test
    fun `a video later played alone no longer brings the playlist, the others still do`() =
        runTest {
            val list = videos("a", "b", "c")
            play(list, 0, "Weekend builds")
            play(list, 1, "Weekend builds")

            playAlone("a")

            assertThat(queues().find("a")).isNull()
            assertThat(queues().find("b")?.index).isEqualTo(1)
        }

    @Test
    fun `a video in two playlists brings the one it was played from last`() =
        runTest {
            play(videos("a", "b"), 0, "First")
            play(videos("x", "a"), 1, "Second")
            assertThat(queues().find("a")?.title).isEqualTo("Second")

            play(videos("a", "b"), 0, "First")
            assertThat(queues().find("a")?.title).isEqualTo("First")
        }

    @Test
    fun `playlists sharing a name are kept apart, and one played again is updated`() =
        runTest {
            play(videos("a", "b"), 0, "Mix")
            play(videos("x", "y"), 0, "Mix")
            assertThat(queues().find("a")?.ids).containsExactly("a", "b").inOrder()

            play(videos("a", "b", "c"), 2, "Mix")
            assertThat(queues().find("a")?.ids).containsExactly("a", "b", "c").inOrder()
            assertThat(queues().find("x")?.ids).containsExactly("x", "y").inOrder()
        }

    @Test
    fun `videos that load while the playlist plays are kept too`() =
        runTest {
            play(videos("a", "b"), 0, "Weekend builds", QueueSourceSpec.PlaylistPages("PL1", "NEXT"))
            play(videos("a", "b", "c"), 0, "Weekend builds")

            queues().find("a").assertIs(listOf("a", "b", "c"), 0, null)
        }

    @Test
    fun `moving through a playlist does not write its videos again`() =
        runTest {
            val list = (0 until 1200).map { video("v$it") }
            play(list, 0, "Long")
            val file = File(root, "recent").listFiles()!!.single { it.name != "index.json" }
            file.setLastModified(1_000_000L)

            play(list, 1, "Long")
            play(list, 399, "Long")
            assertThat(file.lastModified()).isEqualTo(1_000_000L)

            play(list, 450, "Long")
            val reopened = checkNotNull(queues().find("v450"))
            assertThat(reopened.ids).isEqualTo(list.subList(400, 900).map { it.id })
            assertThat(reopened.index).isEqualTo(50)
        }

    @Test
    fun `only the latest playlists are kept`() =
        runTest {
            repeat(RECENT_QUEUE_LIMIT + 1) { play(videos("a$it", "b$it"), 0, "List $it") }

            assertThat(queues().find("a0")).isNull()
            assertThat(queues().find("a1")).isNotNull()
            assertThat(File(root, "recent").listFiles()).hasLength(RECENT_QUEUE_LIMIT + 1)
        }

    @Test
    fun `nothing is kept while history is off, and clearing removes every list`() =
        runTest {
            historyOff = true
            play(videos("a", "b"), 0, "Weekend builds")
            historyOff = false
            assertThat(queues().find("a")).isNull()

            play(videos("a", "b"), 0, "Weekend builds")
            queues().clear()
            assertThat(queues().find("a")).isNull()
            assertThat(File(root, "recent").exists()).isFalse()
        }

    @Test
    fun `a queue that is not on the playing video yet changes nothing`() =
        runTest {
            val list = videos("a", "b")
            play(list, 0, "Weekend builds")

            queues().onPlaying(video("a"), list, 1, "Weekend builds", null)

            assertThat(queues().find("a")?.index).isEqualTo(0)
            assertThat(queues().find("b")).isNull()
        }

    @Test
    fun `a queue without a name counts as played alone`() =
        runTest {
            play(videos("a", "b"), 0, "Weekend builds")
            play(videos("a", "z"), 0, null)

            assertThat(queues().find("a")).isNull()
        }
}
