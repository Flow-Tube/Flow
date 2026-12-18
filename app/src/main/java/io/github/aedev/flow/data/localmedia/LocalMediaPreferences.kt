package io.github.aedev.flow.data.localmedia

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.localMediaStore by safePreferencesDataStore(name = "local_media", scope = StoreScope.DEVICE)

/** What the local library hides, and how it is laid out. Defaults match what it always hid. */
data class LocalMediaSettings(
    /** Voice notes, recordings and chat app media, found by their folder names. */
    val hideAppAudio: Boolean = true,
    /** Songs shorter than this are hidden; 0 shows every length. */
    val minAudioSeconds: Int = DEFAULT_MIN_AUDIO_SECONDS,
    /** Folders the viewer hid, by MediaStore bucket id. */
    val hiddenFolderIds: Set<String> = emptySet(),
    /** The names those folders had when hidden, so one deleted since still reads as itself. */
    val hiddenFolderNames: Map<String, String> = emptyMap(),
    /** Single files the viewer hid, by media id. */
    val hiddenFileIds: Set<String> = emptySet(),
    val showVideos: Boolean = true,
    val showMusic: Boolean = true,
    /** Files the viewer marked as favourites, by media id. */
    val favouriteIds: Set<String> = emptySet(),
    val showContinueWatching: Boolean = true,
    /** When each file was taken off Continue watching; playing it again later brings it back. */
    val continueDismissedAtMs: Map<String, Long> = emptyMap(),
    /** Null follows the window: a list on phones, a grid on wider windows. */
    val videosAsGrid: Boolean? = null,
) {
    companion object {
        const val DEFAULT_MIN_AUDIO_SECONDS = 60
        val MIN_AUDIO_CHOICES = listOf(0, 10, 30, 60)
    }

    // Both off can only come from an edited or restored store: an empty library helps nobody, so it shows both.
    val readsVideos: Boolean get() = showVideos || !showMusic
    val readsMusic: Boolean get() = showMusic || !showVideos
}

/** The sort and filters the viewer last chose, by name; null and false mean the defaults. */
data class SavedLocalFilters(
    val sort: String? = null,
    val length: String? = null,
    val quality: String? = null,
    val portraitOnly: Boolean = false,
    val unwatchedOnly: Boolean = false,
    val favouritesOnly: Boolean = false,
)

@Singleton
class LocalMediaPreferences
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private object Keys {
            val HIDE_APP_AUDIO = booleanPreferencesKey("hide_app_audio")
            val MIN_AUDIO_SECONDS = intPreferencesKey("min_audio_seconds")
            val HIDDEN_FOLDERS = stringSetPreferencesKey("hidden_folder_ids")
            val HIDDEN_FOLDER_NAMES = stringSetPreferencesKey("hidden_folder_names")
            val HIDDEN_FILES = stringSetPreferencesKey("hidden_file_ids")
            val SHOW_VIDEOS = booleanPreferencesKey("show_videos")
            val SHOW_MUSIC = booleanPreferencesKey("show_music")
            val FAVOURITES = stringSetPreferencesKey("favourite_ids")
            val SHOW_CONTINUE_WATCHING = booleanPreferencesKey("show_continue_watching")
            val CONTINUE_DISMISSED = stringSetPreferencesKey("continue_dismissed")
            val VIDEOS_AS_GRID = booleanPreferencesKey("videos_as_grid")
            val SORT = stringPreferencesKey("sort")
            val LENGTH = stringPreferencesKey("length_filter")
            val QUALITY = stringPreferencesKey("quality_filter")
            val PORTRAIT_ONLY = booleanPreferencesKey("portrait_only")
            val UNWATCHED_ONLY = booleanPreferencesKey("unwatched_only")
            val FAVOURITES_ONLY = booleanPreferencesKey("favourites_only")
        }

        val savedFilters: Flow<SavedLocalFilters> =
            context.localMediaStore.data
                .map { prefs ->
                    SavedLocalFilters(
                        sort = prefs[Keys.SORT],
                        length = prefs[Keys.LENGTH],
                        quality = prefs[Keys.QUALITY],
                        portraitOnly = prefs[Keys.PORTRAIT_ONLY] ?: false,
                        unwatchedOnly = prefs[Keys.UNWATCHED_ONLY] ?: false,
                        favouritesOnly = prefs[Keys.FAVOURITES_ONLY] ?: false,
                    )
                }.distinctUntilChanged()

        suspend fun saveFilters(filters: SavedLocalFilters) =
            context.localMediaStore.edit {
                filters.sort?.let { value -> it[Keys.SORT] = value } ?: it.remove(Keys.SORT)
                filters.length?.let { value -> it[Keys.LENGTH] = value } ?: it.remove(Keys.LENGTH)
                filters.quality?.let { value -> it[Keys.QUALITY] = value } ?: it.remove(Keys.QUALITY)
                it[Keys.PORTRAIT_ONLY] = filters.portraitOnly
                it[Keys.UNWATCHED_ONLY] = filters.unwatchedOnly
                it[Keys.FAVOURITES_ONLY] = filters.favouritesOnly
            }

        val settings: Flow<LocalMediaSettings> =
            context.localMediaStore.data
                .map { prefs ->
                    LocalMediaSettings(
                        hideAppAudio = prefs[Keys.HIDE_APP_AUDIO] ?: true,
                        minAudioSeconds = prefs[Keys.MIN_AUDIO_SECONDS] ?: LocalMediaSettings.DEFAULT_MIN_AUDIO_SECONDS,
                        hiddenFolderIds = prefs[Keys.HIDDEN_FOLDERS].orEmpty(),
                        hiddenFolderNames = decodeKeyed(prefs[Keys.HIDDEN_FOLDER_NAMES].orEmpty()),
                        hiddenFileIds = prefs[Keys.HIDDEN_FILES].orEmpty(),
                        showVideos = prefs[Keys.SHOW_VIDEOS] ?: true,
                        showMusic = prefs[Keys.SHOW_MUSIC] ?: true,
                        favouriteIds = prefs[Keys.FAVOURITES].orEmpty(),
                        showContinueWatching = prefs[Keys.SHOW_CONTINUE_WATCHING] ?: true,
                        continueDismissedAtMs =
                            decodeKeyed(prefs[Keys.CONTINUE_DISMISSED].orEmpty())
                                .mapNotNull { (id, at) -> at.toLongOrNull()?.let { id to it } }
                                .toMap(),
                        videosAsGrid = prefs[Keys.VIDEOS_AS_GRID],
                    )
                }.distinctUntilChanged()

        suspend fun setHideAppAudio(hide: Boolean) = context.localMediaStore.edit { it[Keys.HIDE_APP_AUDIO] = hide }

        suspend fun setMinAudioSeconds(seconds: Int) = context.localMediaStore.edit { it[Keys.MIN_AUDIO_SECONDS] = seconds }

        /** [folderName] is kept beside a hidden folder, so the settings page can still name it once it is gone. */
        suspend fun setFolderHidden(
            folderId: String,
            hidden: Boolean,
            folderName: String = "",
        ) = context.localMediaStore.edit {
            val current = it[Keys.HIDDEN_FOLDERS].orEmpty()
            it[Keys.HIDDEN_FOLDERS] = if (hidden) current + folderId else current - folderId
            val names = decodeKeyed(it[Keys.HIDDEN_FOLDER_NAMES].orEmpty()) - folderId
            val kept = if (hidden && folderName.isNotBlank()) names + (folderId to folderName) else names
            it[Keys.HIDDEN_FOLDER_NAMES] = encodeKeyed(kept)
        }

        suspend fun setFilesHidden(
            mediaIds: Collection<String>,
            hidden: Boolean,
        ) = context.localMediaStore.edit {
            val current = it[Keys.HIDDEN_FILES].orEmpty()
            it[Keys.HIDDEN_FILES] = if (hidden) current + mediaIds else current - mediaIds.toSet()
        }

        suspend fun setShowVideos(show: Boolean) = context.localMediaStore.edit { it[Keys.SHOW_VIDEOS] = show }

        suspend fun setShowMusic(show: Boolean) = context.localMediaStore.edit { it[Keys.SHOW_MUSIC] = show }

        /** Whether one file is a favourite, for the player's like button (#2866). */
        fun isFavourite(mediaId: String): Flow<Boolean> =
            context.localMediaStore.data
                .map { mediaId in it[Keys.FAVOURITES].orEmpty() }
                .distinctUntilChanged()

        suspend fun setFavourite(
            mediaIds: Collection<String>,
            favourite: Boolean,
        ) = context.localMediaStore.edit {
            val current = it[Keys.FAVOURITES].orEmpty()
            it[Keys.FAVOURITES] = if (favourite) current + mediaIds else current - mediaIds.toSet()
        }

        suspend fun setShowContinueWatching(show: Boolean) = context.localMediaStore.edit { it[Keys.SHOW_CONTINUE_WATCHING] = show }

        suspend fun dismissFromContinueWatching(
            mediaId: String,
            atMs: Long,
        ) = context.localMediaStore.edit {
            val dismissed = decodeKeyed(it[Keys.CONTINUE_DISMISSED].orEmpty()) + (mediaId to atMs.toString())
            it[Keys.CONTINUE_DISMISSED] = encodeKeyed(dismissed)
        }

        suspend fun setVideosAsGrid(grid: Boolean) = context.localMediaStore.edit { it[Keys.VIDEOS_AS_GRID] = grid }
    }

private const val KEY_SEPARATOR = '\t'

// Bucket and media ids never hold a tab, so the first one ends the id and the value may hold more.
internal fun decodeKeyed(stored: Set<String>): Map<String, String> =
    stored
        .mapNotNull { entry ->
            val id = entry.substringBefore(KEY_SEPARATOR, missingDelimiterValue = "")
            id.takeIf { it.isNotEmpty() }?.let { it to entry.substringAfter(KEY_SEPARATOR) }
        }.toMap()

internal fun encodeKeyed(values: Map<String, String>): Set<String> = values.mapTo(HashSet()) { (id, value) -> "$id$KEY_SEPARATOR$value" }
