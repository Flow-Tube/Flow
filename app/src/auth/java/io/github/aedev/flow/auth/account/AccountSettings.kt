package io.github.aedev.flow.auth.account

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.youtubeAccountStore by safePreferencesDataStore(name = "youtube_account", scope = StoreScope.PROFILE_PRIVATE)

/** This profile's choices about the YouTube account, kept out of backups and device sync with the account itself. */
@Singleton
class AccountSettings
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Likes, dislikes and subscription changes made in Flow also go to the account. */
        val mirrorActions: Flow<Boolean> = context.youtubeAccountStore.data.map { it[MIRROR_ACTIONS] ?: true }

        /** What the viewer watches in Flow is added to the account's YouTube history. */
        val reportHistory: Flow<Boolean> = context.youtubeAccountStore.data.map { it[REPORT_HISTORY] ?: true }

        /** Signing out first saves the account's playlists in Flow. */
        val keepPlaylists: Flow<Boolean> = context.youtubeAccountStore.data.map { it[KEEP_PLAYLISTS] ?: true }

        suspend fun setKeepPlaylists(enabled: Boolean) {
            context.youtubeAccountStore.edit { it[KEEP_PLAYLISTS] = enabled }
        }

        suspend fun setReportHistory(enabled: Boolean) {
            context.youtubeAccountStore.edit { it[REPORT_HISTORY] = enabled }
        }

        suspend fun setMirrorActions(enabled: Boolean) {
            context.youtubeAccountStore.edit { it[MIRROR_ACTIONS] = enabled }
        }

        /** The accounts, by a digest of their key, already asked whether Flow's own playlists should move to them. */
        val moveOffered: Flow<Set<String>> = context.youtubeAccountStore.data.map { it[MOVE_OFFERED].orEmpty() }

        suspend fun setMoveOffered(accountDigest: String) {
            context.youtubeAccountStore.edit { it[MOVE_OFFERED] = it[MOVE_OFFERED].orEmpty() + accountDigest }
        }

        /** The account's plan as last read, see [StoredPlan]. */
        val plan: Flow<String?> = context.youtubeAccountStore.data.map { it[PLAN] }

        suspend fun setPlan(plan: String) {
            context.youtubeAccountStore.edit { it[PLAN] = plan }
        }

        /** When a stream of the account last read past its first minute, see [StreamCheck]. */
        val streamCheck: Flow<String?> = context.youtubeAccountStore.data.map { it[STREAM_CHECK] }

        suspend fun setStreamCheck(check: String) {
            context.youtubeAccountStore.edit { it[STREAM_CHECK] = check }
        }

        /** Whether the song cache was emptied once for Premium's better streams. */
        val songsRefreshed: Flow<Boolean> = context.youtubeAccountStore.data.map { it[SONGS_REFRESHED] ?: false }

        suspend fun setSongsRefreshed() {
            context.youtubeAccountStore.edit { it[SONGS_REFRESHED] = true }
        }

        /** Forgets the account's choices; that the song cache was emptied is about this device, so it stays. */
        suspend fun clear() {
            context.youtubeAccountStore.edit {
                val refreshed = it[SONGS_REFRESHED]
                it.clear()
                if (refreshed != null) it[SONGS_REFRESHED] = refreshed
            }
        }

        private companion object {
            val MIRROR_ACTIONS = booleanPreferencesKey("mirror_actions")
            val REPORT_HISTORY = booleanPreferencesKey("report_history")
            val PLAN = stringPreferencesKey("plan")
            val STREAM_CHECK = stringPreferencesKey("stream_check")
            val SONGS_REFRESHED = booleanPreferencesKey("songs_refreshed")
            val KEEP_PLAYLISTS = booleanPreferencesKey("keep_playlists")
            val MOVE_OFFERED = stringSetPreferencesKey("playlist_move_offered")
        }
    }
