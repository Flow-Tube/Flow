package io.github.aedev.flow.ui.screens.settings.localmedia

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.localmedia.LocalLibrary
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import io.github.aedev.flow.data.localmedia.LocalMediaPreferences
import io.github.aedev.flow.data.localmedia.LocalMediaRepository
import io.github.aedev.flow.data.localmedia.LocalMediaSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val SHARING_TIMEOUT_MS = 5_000L

/** A folder of the local library and whether it is shown; [name] is null when neither the device nor the saved names have one. */
data class LocalFolderSetting(
    val id: String,
    val name: String?,
    val fileCount: Int,
    val shown: Boolean,
    /** False for a hidden folder a full read of the device did not find. */
    val onDevice: Boolean = true,
)

/** What the page lists: every folder, then the single files the viewer hid. */
data class LocalLibraryEntries(
    val folders: List<LocalFolderSetting> = emptyList(),
    val hiddenFiles: List<LocalMediaItem> = emptyList(),
)

@HiltViewModel
class LocalMediaSettingsViewModel
    @Inject
    constructor(
        private val repository: LocalMediaRepository,
        private val preferences: LocalMediaPreferences,
    ) : ViewModel() {
        val settings: StateFlow<LocalMediaSettings> =
            preferences.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SHARING_TIMEOUT_MS), LocalMediaSettings())

        val entries: StateFlow<LocalLibraryEntries> =
            combine(repository.library, preferences.settings, ::libraryEntries)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SHARING_TIMEOUT_MS), LocalLibraryEntries())

        fun setHideAppAudio(hide: Boolean) {
            viewModelScope.launch { preferences.setHideAppAudio(hide) }
        }

        fun setMinAudioSeconds(seconds: Int) {
            viewModelScope.launch { preferences.setMinAudioSeconds(seconds) }
        }

        fun setShowVideos(show: Boolean) {
            viewModelScope.launch {
                preferences.setShowVideos(show)
                repository.readAgain()
            }
        }

        fun setShowMusic(show: Boolean) {
            viewModelScope.launch {
                preferences.setShowMusic(show)
                repository.readAgain()
            }
        }

        fun setShowContinueWatching(show: Boolean) {
            viewModelScope.launch { preferences.setShowContinueWatching(show) }
        }

        fun setFolderShown(
            folder: LocalFolderSetting,
            shown: Boolean,
        ) {
            viewModelScope.launch { preferences.setFolderHidden(folder.id, hidden = !shown, folderName = folder.name.orEmpty()) }
        }

        fun showFile(item: LocalMediaItem) {
            viewModelScope.launch { preferences.setFilesHidden(listOf(item.mediaId), hidden = false) }
        }
    }

/** Every folder the device holds media in, by name, then hidden folders it no longer has. Pure, for tests. */
internal fun libraryEntries(
    library: LocalLibrary,
    settings: LocalMediaSettings,
): LocalLibraryEntries {
    val files = library.videos + library.music
    val present =
        files
            .filter { it.folderId.isNotEmpty() }
            .groupBy { it.folderId }
            .map { (id, items) ->
                LocalFolderSetting(
                    id = id,
                    name =
                        items
                            .first()
                            .folderLabel()
                            .ifBlank { settings.hiddenFolderNames[id].orEmpty() }
                            .ifBlank { null },
                    fileCount = items.size,
                    shown = id !in settings.hiddenFolderIds,
                )
            }
    // Only a read of both kinds can tell that a folder is gone; a kind that was skipped may still hold it.
    val readEverything = settings.readsVideos && settings.readsMusic && !library.failed
    val presentIds = present.mapTo(HashSet()) { it.id }
    val absent =
        (settings.hiddenFolderIds - presentIds).map { id ->
            LocalFolderSetting(id, settings.hiddenFolderNames[id], fileCount = 0, shown = false, onDevice = !readEverything)
        }
    val byName = compareBy<LocalFolderSetting, String?>(nullsLast()) { it.name?.lowercase() }
    return LocalLibraryEntries(
        folders = present.sortedWith(byName) + absent.sortedWith(byName),
        hiddenFiles = files.filter { it.mediaId in settings.hiddenFileIds }.sortedBy { it.title.lowercase() },
    )
}

// MediaStore leaves the bucket name empty for files at the top of storage; the path's last folder is the next best.
private fun LocalMediaItem.folderLabel(): String = folderName.ifBlank { path.trimEnd('/').substringAfterLast('/') }
