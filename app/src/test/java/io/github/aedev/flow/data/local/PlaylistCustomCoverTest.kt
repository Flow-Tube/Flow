package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.dao.PlaylistDao
import io.github.aedev.flow.data.local.dao.VideoDao
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.coverUrl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlaylistCustomCoverTest {
    private val dao = mockk<PlaylistDao>(relaxed = true)
    private val covers = mockk<PlaylistCoverStore>(relaxed = true)
    private val repository = PlaylistRepository(dao, mockk<VideoDao>(relaxed = true), covers)

    private fun playlist(
        thumbnailUrl: String = "https://i.ytimg.com/vi/first/hq720.jpg",
        customCover: String? = null,
        position: Int = 0,
    ) = PlaylistEntity(
        id = "p1",
        name = "Mix",
        description = "",
        thumbnailUrl = thumbnailUrl,
        isPrivate = false,
        createdAt = 1L,
        isUserCreated = true,
        position = position,
        customCover = customCover,
    )

    @Test
    fun aChosenCoverIsDrawnOverTheFirstEntrys() {
        assertThat(playlist(customCover = "https://lh3.googleusercontent.com/c=w1080-h1080").coverUrl)
            .isEqualTo("https://lh3.googleusercontent.com/c=w1080-h1080")
        assertThat(playlist(customCover = null).coverUrl).isEqualTo("https://i.ytimg.com/vi/first/hq720.jpg")
        assertThat(playlist(customCover = " ").coverUrl).isEqualTo("https://i.ytimg.com/vi/first/hq720.jpg")
    }

    @Test
    fun resavingAPlaylistKeepsItsChosenCover() =
        runTest {
            coEvery { dao.getPlaylist("p1") } returns playlist(customCover = "file:///covers/p1/cover-1", position = 4)
            coEvery { dao.insertPlaylist(any()) } answers { callOriginal() }
            val written = slot<PlaylistEntity>()
            coEvery { dao.insertPlaylistRow(capture(written)) } returns Unit

            dao.insertPlaylist(playlist(thumbnailUrl = "https://i.ytimg.com/vi/new/hq720.jpg"))

            assertThat(written.captured.customCover).isEqualTo("file:///covers/p1/cover-1")
            assertThat(written.captured.thumbnailUrl).isEqualTo("https://i.ytimg.com/vi/new/hq720.jpg")
            assertThat(written.captured.position).isEqualTo(4)
        }

    @Test
    fun aSongCoverOrAutomaticLeavesNoImageFileBehind() =
        runTest {
            repository.setCustomCover("p1", "https://lh3.googleusercontent.com/c=w1080-h1080")
            repository.setCustomCover("p1", null)

            coVerifyOrder {
                dao.setCustomCover("p1", "https://lh3.googleusercontent.com/c=w1080-h1080")
                covers.delete("p1")
                dao.setCustomCover("p1", null)
                covers.delete("p1")
            }
        }

    @Test
    fun anImageThatCannotBeReadChangesNothing() =
        runTest {
            coEvery { covers.save("p1", any()) } returns null

            assertThat(repository.setCustomCoverImage("p1", mockk())).isFalse()
            coVerify(exactly = 0) { dao.setCustomCover(any(), any()) }
        }

    @Test
    fun deletingAPlaylistDeletesItsImage() =
        runTest {
            repository.deletePlaylist("p1")

            coVerify { covers.delete("p1") }
        }

    @Test
    fun onlyImagesOnThisDeviceStayOutOfBackups() {
        assertThat(PlaylistCoverStore.isOnDevice("file:///data/user/0/x/files/playlist-covers/p1/cover-1")).isTrue()
        assertThat(PlaylistCoverStore.isOnDevice("https://lh3.googleusercontent.com/c=w1080-h1080")).isFalse()
        assertThat(PlaylistCoverStore.isOnDevice(null)).isFalse()
    }
}
