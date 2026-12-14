package io.github.aedev.flow.auth.account

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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

        suspend fun clear() {
            context.youtubeAccountStore.edit { it.clear() }
        }

        private companion object {
            val MIRROR_ACTIONS = booleanPreferencesKey("mirror_actions")
            val REPORT_HISTORY = booleanPreferencesKey("report_history")
            val MOVE_OFFERED = stringSetPreferencesKey("playlist_move_offered")
        }
    }
