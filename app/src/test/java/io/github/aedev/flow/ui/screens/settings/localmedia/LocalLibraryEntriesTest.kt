package io.github.aedev.flow.ui.screens.settings.localmedia

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.localmedia.LocalLibrary
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import io.github.aedev.flow.data.localmedia.LocalMediaSettings
import io.github.aedev.flow.data.localmedia.decodeFolderNames
import io.github.aedev.flow.data.localmedia.encodeFolderNames
import org.junit.Test

class LocalLibraryEntriesTest {
    private fun file(
        id: Long,
        folderId: String,
        folderName: String,
        isVideo: Boolean = true,
    ) = LocalMediaItem(
        id = id,
        isVideo = isVideo,
        contentUri = "content://media/external/file/$id",
        title = "File $id",
        durationMs = 60_000,
        sizeBytes = 10,
        dateAddedMs = id,
        folderId = folderId,
        folderName = folderName,
    )

    private val library =
        LocalLibrary(
            videos = listOf(file(1, "10", "Camera"), file(2, "10", "Camera")),
            music = listOf(file(3, "20", "Music", isVideo = false), file(4, "30", "Audiobooks", isVideo = false)),
        )

    @Test
    fun `every folder is listed by name with its count and switch`() {
        val entries = libraryEntries(library, LocalMediaSettings(hiddenFolderIds = setOf("30")))

        assertThat(entries.folders.map { it.name }).containsExactly("Audiobooks", "Camera", "Music").inOrder()
        assertThat(entries.folders.map { it.fileCount }).containsExactly(1, 2, 1).inOrder()
        assertThat(entries.folders.map { it.shown }).containsExactly(false, true, true).inOrder()
    }

    @Test
    fun `a hidden folder the device no longer has keeps its saved name`() {
        val settings = LocalMediaSettings(hiddenFolderIds = setOf("99", "98"), hiddenFolderNames = mapOf("99" to "Old trip"))
        val gone = libraryEntries(library, settings).folders.filter { it.fileCount == 0 }

        assertThat(gone.map { it.name }).containsExactly("Old trip", null).inOrder()
        assertThat(gone.map { it.onDevice }).containsExactly(false, false)
    }

    @Test
    fun `a folder missing from a read that skipped a kind is not called gone`() {
        val settings = LocalMediaSettings(hiddenFolderIds = setOf("99"), showMusic = false)

        assertThat(libraryEntries(library, settings).folders.last().onDevice).isTrue()
        assertThat(libraryEntries(LocalLibrary(failed = true), LocalMediaSettings(hiddenFolderIds = setOf("99"))).folders.single().onDevice)
            .isTrue()
    }

    @Test
    fun `hidden files are listed by title`() {
        val entries = libraryEntries(library, LocalMediaSettings(hiddenFileIds = setOf("local_3", "local_1", "local_77")))

        assertThat(entries.hiddenFiles.map { it.id }).containsExactly(1L, 3L).inOrder()
    }

    @Test
    fun `saved folder names survive a round trip, tabs and all`() {
        val names = mapOf("10" to "Camera", "20" to "A\tB")

        assertThat(decodeFolderNames(encodeFolderNames(names))).isEqualTo(names)
        assertThat(decodeFolderNames(setOf("no separator", "\tname"))).isEmpty()
    }
}
