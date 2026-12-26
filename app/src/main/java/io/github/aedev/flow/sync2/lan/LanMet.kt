package io.github.aedev.flow.sync2.lan

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// Never synced and never backed up: the times are this device's own.
private val Context.lanMetDataStore by safePreferencesDataStore(name = "linked_lan_met", scope = StoreScope.DEVICE)
private val GROUP = stringPreferencesKey("group")

/** When a sync of the group last reached its server or WebDAV folder. No device id reads "store". */
private val STORE_SYNCED = longPreferencesKey("store")
private const val TAG = "LanMet"

/** Times kept for another group are dropped before the first one of [group]. */
private fun MutablePreferences.keepFor(group: String) {
    if (this[GROUP] != group) {
        clear()
        this[GROUP] = group
    }
}

/** Notes that this device synced with [did] of [group] at [at]. */
internal fun MutablePreferences.noteMet(
    group: String,
    did: String,
    at: Long,
) {
    keepFor(group)
    this[longPreferencesKey(did)] = at
}

/** Notes that a sync of [group] reached its server or WebDAV folder at [at]. */
internal fun MutablePreferences.noteStoreSynced(
    group: String,
    at: Long,
) {
    keepFor(group)
    this[STORE_SYNCED] = at
}

/** When this device last synced with each device of [group]; nothing for another group. */
internal fun Preferences.metIn(group: String): Map<String, Long> {
    if (this[GROUP] != group) return emptyMap()
    return asMap()
        .filterKeys { it != STORE_SYNCED }
        .mapNotNull { (key, value) -> (value as? Long)?.let { key.name to it } }
        .toMap()
}

/**
 * When this device last really synced in [group]: its last session with a device on the network, or the
 * last sync its server or WebDAV folder answered. A sync that reached neither, such as on another
 * network, doesn't count (#936).
 */
internal fun Preferences.syncedIn(group: String): Long? {
    if (this[GROUP] != group) return null
    return (metIn(group).values + listOfNotNull(this[STORE_SYNCED])).maxOrNull()
}

/** When this device last synced with each member of its group on this network, and with its store, across restarts. */
@Singleton
class LanMet
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val store = context.applicationContext.lanMetDataStore

        suspend fun met(
            group: String,
            did: String,
            at: Long,
        ) {
            try {
                store.edit { it.noteMet(group, did, at) }
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't note a LAN session", e)
            }
        }

        suspend fun times(group: String): Map<String, Long> = store.data.first().metIn(group)

        suspend fun storeSynced(
            group: String,
            at: Long,
        ) {
            try {
                store.edit { it.noteStoreSynced(group, at) }
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't note a sync with the store", e)
            }
        }

        suspend fun syncedAt(group: String): Long? = store.data.first().syncedIn(group)
    }
