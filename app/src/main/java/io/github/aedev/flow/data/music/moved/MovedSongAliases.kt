package io.github.aedev.flow.data.music.moved

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** A song's new id and when YouTube Music last gave it. */
internal data class MovedSongAlias(
    val newId: String,
    val atMs: Long,
) {
    /** Rechecked after [MAX_AGE_MS]: the target differs by region and can move again. */
    fun isFresh(nowMs: Long): Boolean = nowMs - atMs in 0 until MAX_AGE_MS

    fun encoded(): String = "$atMs$SEPARATOR$newId"

    companion object {
        val MAX_AGE_MS = TimeUnit.DAYS.toMillis(30)
        private const val SEPARATOR = "|"

        fun decode(stored: String): MovedSongAlias? {
            val atMs = stored.substringBefore(SEPARATOR, "").toLongOrNull() ?: return null
            val newId = stored.substringAfter(SEPARATOR, "").takeIf(String::isNotEmpty) ?: return null
            return MovedSongAlias(newId, atMs)
        }
    }
}

private val Context.movedSongStore by safePreferencesDataStore(name = "moved_songs", scope = StoreScope.DEVICE)

/** Old id to new id, kept across launches so a moved song is looked up once a month, not once a play. */
internal class MovedSongAliases(
    private val context: Context,
) {
    suspend fun get(oldId: String): MovedSongAlias? =
        context.movedSongStore.data
            .first()[stringPreferencesKey(oldId)]
            ?.let(MovedSongAlias::decode)

    suspend fun put(
        oldId: String,
        alias: MovedSongAlias,
    ) {
        context.movedSongStore.edit { preferences ->
            preferences[stringPreferencesKey(oldId)] = alias.encoded()
            val overflow = preferences.asMap().size - MAX_ENTRIES
            if (overflow > 0) {
                preferences
                    .asMap()
                    .entries
                    .sortedBy { (it.value as? String)?.let(MovedSongAlias::decode)?.atMs ?: 0L }
                    .take(overflow)
                    .forEach { preferences -= it.key }
            }
        }
    }

    suspend fun remove(oldId: String) {
        context.movedSongStore.edit { it.remove(stringPreferencesKey(oldId)) }
    }

    private companion object {
        const val MAX_ENTRIES = 500
    }
}
