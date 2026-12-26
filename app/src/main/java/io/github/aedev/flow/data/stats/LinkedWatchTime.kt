package io.github.aedev.flow.data.stats

import android.content.Context
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.profile.StoreScope
import io.github.aedev.flow.data.recommendation.music.MusicBrainEngine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class StoredLinkedTime(
    val ledger: String? = null,
    val days: Map<String, DeviceDayTime> = emptyMap(),
)

/**
 * The recap time linked devices share (#2675): this profile's ledger id, which its own days go out under, and
 * the days other devices sent. Those days only ever add to the recap's totals; this device's own ledgers stay
 * the only source of its channels, videos and hours.
 */
@Singleton
class LinkedWatchTime
    @Inject
    constructor(
        @ApplicationContext appContext: Context,
        private val videoStats: VideoStatsRecorder,
        private val musicBrain: MusicBrainEngine,
    ) {
        private val store: DataStore<StoredLinkedTime> =
            DataStoreFactory.create(
                serializer = StoredLinkedTimeSerializer,
                corruptionHandler = ReplaceFileCorruptionHandler { StoredLinkedTime() },
                produceFile = { ProfileFiles.dataStore(appContext, StoreScope.PROFILE_LIBRARY, FILE_NAME) },
            )

        /** This profile's ledger id, made the first time it is asked for. */
        suspend fun ledger(): String =
            store
                .updateData { if (it.ledger == null) it.copy(ledger = UUID.randomUUID().toString()) else it }
                .ledger
                .orEmpty()

        /** Takes [ledger] from a restored backup, so the restored days keep going out under it. */
        suspend fun restoreLedger(ledger: String) {
            store.updateData { stored -> stored.copy(ledger = ledger, days = stored.days.filterValues { it.ledger != ledger }) }
        }

        /** This device's own days, named [device] and stamped [hlc]. */
        suspend fun ownDays(
            device: String,
            hlc: String,
        ): List<DeviceDayTime> = ownDeviceDays(ledger(), device, hlc, videoStats.snapshot(), musicBrain.listeningStats())

        /** Keeps [days] from other devices, merged with what it holds. */
        suspend fun receive(days: List<DeviceDayTime>) {
            val own = ledger()
            store.updateData { it.copy(days = mergeDeviceDays(it.days, days, own)) }
        }

        /** Every day other devices sent. */
        suspend fun otherDays(): List<DeviceDayTime> =
            runCatching {
                val stored = store.data.first()
                stored.days.values.filter { it.ledger != stored.ledger }
            }.onFailure { Log.w(TAG, "Linked watch time unreadable", it) }
                .getOrDefault(emptyList())

        private companion object {
            const val TAG = "LinkedWatchTime"
            const val FILE_NAME = "flow_linked_watch_time_v1.json"
        }
    }

private object StoredLinkedTimeSerializer : Serializer<StoredLinkedTime> {
    override val defaultValue = StoredLinkedTime()

    override suspend fun readFrom(input: InputStream): StoredLinkedTime =
        try {
            val text = input.readBytes().decodeToString()
            if (text.isBlank()) defaultValue else LedgerJson.decodeFromString(StoredLinkedTime.serializer(), text)
        } catch (e: SerializationException) {
            throw CorruptionException("Corrupted linked watch time", e)
        }

    override suspend fun writeTo(
        t: StoredLinkedTime,
        output: OutputStream,
    ) {
        output.write(LedgerJson.encodeToString(StoredLinkedTime.serializer(), t).encodeToByteArray())
    }
}
