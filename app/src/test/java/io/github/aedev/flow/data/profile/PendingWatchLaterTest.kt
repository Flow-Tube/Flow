package io.github.aedev.flow.data.profile

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PendingWatchLaterTest {
    private val root = Files.createTempDirectory("profiles").toFile()
    private val saved = mutableListOf<Pair<Video, Long>>()
    private var saveFails = false
    private var now = 100L

    private fun fileOf(id: String) = File(root, "$id/${PendingWatchLater.FILE_NAME}")

    private fun runningAs(id: String) =
        PendingWatchLater(
            runningFile = { fileOf(id) },
            fileOf = ::fileOf,
            save = { video, savedAt ->
                if (saveFails) error("database locked")
                saved += video to savedAt
            },
            clock = { now++ },
        )

    private fun video(id: String) =
        Video(
            id = id,
            title = "Title $id",
            channelName = "Channel",
            channelId = "UC1",
            thumbnailUrl = "https://i.ytimg.com/$id.jpg",
            duration = 61,
            viewCount = 5,
            uploadDate = "2 days ago",
            timestamp = 42,
            isShort = true,
        )

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `a video saved for another profile joins its Watch Later when it opens, with the time it was saved`() =
        runTest {
            val default = runningAs("default")
            assertThat(default.toggle("movies", video("a"))).isTrue()
            assertThat(default.toggle("movies", video("b"))).isTrue()

            runningAs("movies").apply()

            assertThat(saved).containsExactly(video("a") to 100L, video("b") to 101L).inOrder()
            assertThat(fileOf("movies").exists()).isFalse()
        }

    @Test
    fun `another profile opening leaves the list alone`() =
        runTest {
            runningAs("default").toggle("movies", video("a"))

            runningAs("kids").apply()

            assertThat(saved).isEmpty()
            assertThat(fileOf("movies").exists()).isTrue()
        }

    @Test
    fun `a second tap takes the video back`() =
        runTest {
            val default = runningAs("default")
            default.toggle("movies", video("a"))
            default.toggle("movies", video("b"))

            assertThat(default.toggle("movies", video("a"))).isFalse()
            assertThat(default.holding("a", listOf("movies", "kids"))).isEmpty()
            assertThat(default.holding("b", listOf("movies", "kids"))).containsExactly("movies")

            default.toggle("movies", video("b"))
            assertThat(fileOf("movies").exists()).isFalse()
        }

    @Test
    fun `a list that could not be saved waits for the next start`() =
        runTest {
            runningAs("default").toggle("movies", video("a"))
            saveFails = true
            runningAs("movies").apply()
            assertThat(fileOf("movies").exists()).isTrue()

            saveFails = false
            runningAs("movies").apply()

            assertThat(saved.map { it.first.id }).containsExactly("a")
        }

    @Test
    fun `an unreadable list is dropped`() =
        runTest {
            fileOf("movies").apply { parentFile?.mkdirs() }.writeText("{broken")

            runningAs("movies").apply()

            assertThat(saved).isEmpty()
            assertThat(fileOf("movies").exists()).isFalse()
        }
}
