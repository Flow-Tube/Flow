package io.github.aedev.flow.ui.screens.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.localmedia.LocalLibrary
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import io.github.aedev.flow.data.localmedia.LocalMediaSettings
import io.github.aedev.flow.ui.components.shared.MediaKind
import org.junit.Test

class LocalMediaStateTest {
    private fun video(
        id: Long,
        folder: String,
    ) = LocalMediaItem(
        id = id,
        isVideo = true,
        contentUri = "content://media/external/video/media/$id",
        title = "Clip $id",
        durationMs = 60_000,
        sizeBytes = 10,
        dateAddedMs = id,
        folderId = folder,
        folderName = folder,
    )

    private val library = LocalLibrary(videos = listOf(video(1, "camera"), video(2, "camera"), video(3, "whatsapp")))

    @Test
    fun `hidden folders leave the list and are counted`() {
        val state =
            buildState(library, LocalMediaSettings(hiddenFolderIds = setOf("whatsapp")), LocalPlayback(), LocalMediaSelection(), nowMs = 10)

        assertThat(state.items.map { it.id }).containsExactly(2L, 1L).inOrder()
        assertThat(state.hiddenCount).isEqualTo(1)
        assertThat(state.folders.map { it.id }).containsExactly("camera")
    }

    @Test
    fun `an open folder shows only its files`() {
        val state =
            buildState(
                library,
                LocalMediaSettings(),
                LocalPlayback(),
                LocalMediaSelection(view = LocalView.FOLDERS, openFolderId = "whatsapp"),
                nowMs = 10,
            )

        assertThat(state.openFolder?.id).isEqualTo("whatsapp")
        assertThat(state.items.map { it.id }).containsExactly(3L)
    }

    @Test
    fun `the folders view searches every folder`() {
        val folders = LocalMediaSelection(view = LocalView.FOLDERS)
        val searching = folders.copy(filters = LocalFilters(query = "clip 3"))

        assertThat(buildState(library, LocalMediaSettings(), LocalPlayback(), folders, nowMs = 10).listsFolders).isTrue()
        val state = buildState(library, LocalMediaSettings(), LocalPlayback(), searching, nowMs = 10)
        assertThat(state.listsFolders).isFalse()
        assertThat(state.items.map { it.id }).containsExactly(3L)
    }

    @Test
    fun `a search inside an open folder stays in it`() {
        val selection =
            LocalMediaSelection(view = LocalView.FOLDERS, openFolderId = "camera", filters = LocalFilters(query = "clip"))

        val state = buildState(library, LocalMediaSettings(), LocalPlayback(), selection, nowMs = 10)

        assertThat(state.listsFolders).isFalse()
        assertThat(state.items.map { it.id }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `the music tab reads the music list`() {
        val state = buildState(library, LocalMediaSettings(), LocalPlayback(), LocalMediaSelection(kind = MediaKind.Music), nowMs = 10)

        assertThat(state.items).isEmpty()
        assertThat(state.totalCount).isEqualTo(0)
    }

    @Test
    fun `a hidden file leaves the list and is counted`() {
        val state =
            buildState(library, LocalMediaSettings(hiddenFileIds = setOf("local_2")), LocalPlayback(), LocalMediaSelection(), nowMs = 10)

        assertThat(state.items.map { it.id }).containsExactly(3L, 1L).inOrder()
        assertThat(state.hiddenCount).isEqualTo(1)
    }

    @Test
    fun `a kind switched off gives way to the other one`() {
        val musicOnly = LocalMediaSettings(showVideos = false)
        val state =
            buildState(
                library,
                musicOnly,
                LocalPlayback(),
                LocalMediaSelection(view = LocalView.FOLDERS, openFolderId = "camera"),
                nowMs = 10,
            )

        assertThat(state.selection.kind).isEqualTo(MediaKind.Music)
        assertThat(state.selection.openFolderId).isNull()
        assertThat(state.bothKinds).isFalse()
    }

    @Test
    fun `both kinds switched off still shows both`() {
        val neither = LocalMediaSettings(showVideos = false, showMusic = false)
        val state = buildState(library, neither, LocalPlayback(), LocalMediaSelection(), nowMs = 10)

        assertThat(state.selection.kind).isEqualTo(MediaKind.Videos)
        assertThat(state.bothKinds).isTrue()
        assertThat(state.items).hasSize(3)
    }

    @Test
    fun `the favourites chip keeps only favourite files`() {
        val favourites = LocalMediaSelection(filters = LocalFilters(favouritesOnly = true))
        val state = buildState(library, LocalMediaSettings(favouriteIds = setOf("local_3")), LocalPlayback(), favourites, nowMs = 10)

        assertThat(state.items.map { it.id }).containsExactly(3L)
        assertThat(state.selection.filters.isFiltering).isTrue()
    }

    @Test
    fun `a file taken off Continue watching comes back once played again`() {
        val started = LocalPlayback(fraction = mapOf("local_1" to 0.5f), lastPlayedMs = mapOf("local_1" to 100L))
        val dismissed = LocalMediaSettings(continueDismissedAtMs = mapOf("local_1" to 200L))

        assertThat(buildState(library, LocalMediaSettings(), started, LocalMediaSelection(), nowMs = 300).continueWatching).hasSize(1)
        assertThat(buildState(library, dismissed, started, LocalMediaSelection(), nowMs = 300).continueWatching).isEmpty()
        val playedAgain = started.copy(lastPlayedMs = mapOf("local_1" to 250L))
        assertThat(buildState(library, dismissed, playedAgain, LocalMediaSelection(), nowMs = 300).continueWatching).hasSize(1)
    }

    @Test
    fun `Continue watching can be switched off`() {
        val started = LocalPlayback(fraction = mapOf("local_1" to 0.5f), lastPlayedMs = mapOf("local_1" to 100L))
        val off = LocalMediaSettings(showContinueWatching = false)

        assertThat(buildState(library, off, started, LocalMediaSelection(), nowMs = 300).continueWatching).isEmpty()
    }
}
