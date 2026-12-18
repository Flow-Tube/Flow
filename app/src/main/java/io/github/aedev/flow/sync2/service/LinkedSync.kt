package io.github.aedev.flow.sync2.service

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.notification.NotificationHelper
import io.github.aedev.flow.sync.apply.PeerInfo
import io.github.aedev.flow.sync.apply.SyncApplier
import io.github.aedev.flow.sync.crypto.SyncBytes
import io.github.aedev.flow.sync.identity.DeviceIdentity
import io.github.aedev.flow.sync.protocol.CollectionWire
import io.github.aedev.flow.sync.protocol.RecordPages
import io.github.aedev.flow.sync.protocol.SyncCollection
import io.github.aedev.flow.sync2.changes.COLLECTION_TABLES
import io.github.aedev.flow.sync2.changes.IncomingBatch
import io.github.aedev.flow.sync2.changes.TableChanges
import io.github.aedev.flow.sync2.changes.applyBatches
import io.github.aedev.flow.sync2.changes.collectionsToPush
import io.github.aedev.flow.sync2.crypto.MemberSecrets
import io.github.aedev.flow.sync2.data.GroupRecord
import io.github.aedev.flow.sync2.data.KeptBatches
import io.github.aedev.flow.sync2.data.LinkedDatabase
import io.github.aedev.flow.sync2.data.ProfileLinkRow
import io.github.aedev.flow.sync2.data.serverUrl
import io.github.aedev.flow.sync2.data.webDavUrl
import io.github.aedev.flow.sync2.device.DeviceKeys
import io.github.aedev.flow.sync2.device.StoreCredentials
import io.github.aedev.flow.sync2.device.WebDavLogin
import io.github.aedev.flow.sync2.engine.LinkedException
import io.github.aedev.flow.sync2.engine.Session
import io.github.aedev.flow.sync2.engine.collectGarbage
import io.github.aedev.flow.sync2.engine.isDue
import io.github.aedev.flow.sync2.engine.push
import io.github.aedev.flow.sync2.engine.writeSnapshot
import io.github.aedev.flow.sync2.lan.LanMet
import io.github.aedev.flow.sync2.linking.DeviceMeta
import io.github.aedev.flow.sync2.linking.deviceNames
import io.github.aedev.flow.sync2.linking.finishRestore
import io.github.aedev.flow.sync2.linking.rotateEpoch
import io.github.aedev.flow.sync2.store.FileLayout
import io.github.aedev.flow.sync2.store.GroupStore
import io.github.aedev.flow.sync2.store.LocalStore
import io.github.aedev.flow.sync2.store.Remote
import io.github.aedev.flow.sync2.store.ServerStore
import io.github.aedev.flow.sync2.store.StoreException
import io.github.aedev.flow.sync2.store.StoreLogin
import io.github.aedev.flow.sync2.store.WebDavStore
import io.github.aedev.flow.sync2.store.checkFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** When the last sync ran, and why it failed if it did. */
data class LastSync(
    val atMs: Long,
    val error: LinkedError?,
    /** When this device last really synced, which a sync that reached nobody doesn't move (#936). */
    val syncedAtMs: Long? = null,
    /** Devices whose changes this one can't read past one of their objects, sync after sync. */
    val unreadable: Set<String> = emptySet(),
)

/** What one sync applied from one device. */
data class Received(
    val from: String,
    val changes: Int,
)

/**
 * One sync of this device's group, for the worker and for Sync now, one at a time. It runs in every
 * profile; only the linked profile's data is sent and applied.
 */
@Singleton
class LinkedSync
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val db: LinkedDatabase,
        private val keys: DeviceKeys,
        private val applier: SyncApplier,
        private val identity: DeviceIdentity,
        private val local: LocalStore,
        private val indicator: SyncIndicator,
        private val reset: LinkedReset,
        private val credentials: StoreCredentials,
        private val tables: TableChanges,
        private val profiles: LinkedProfiles,
        private val kept: KeptBatches,
        private val leaving: LeftOut,
        private val lanMet: LanMet,
    ) {
        private val running = Mutex()

        /** Stands while a sync runs: still there at the next start means the process died in it. */
        private val unfinished by lazy { File(context.noBackupFilesDir, UNFINISHED_FILE) }
        private val last = MutableStateFlow<LastSync?>(null)
        private val stuck = StuckSenders()

        @Volatile private var unreadable: Set<String> = emptySet()
        private val active = MutableStateFlow(false)
        private val arrivals = MutableSharedFlow<Received>(extraBufferCapacity = 16)

        val lastSync: StateFlow<LastSync?> = last.asStateFlow()

        /** New recovery words a restore's removal had to make, to show once. */
        val replacedWords = MutableStateFlow<String?>(null)

        val syncing: StateFlow<Boolean> = active.asStateFlow()

        /** Each device a sync the user asked for applied changes from. */
        val received: SharedFlow<Received> = arrivals.asSharedFlow()

        /** The group's Flow server, or null for a group that lives on its devices alone. */
        fun server(
            record: GroupRecord,
            device: MemberSecrets,
        ): ServerStore? = record.serverUrl?.let { ServerStore.connect(it, device, record.instance, record.groupId) }

        /** The group's shared store: its Flow server or WebDAV folder, or null for a group on its devices alone. */
        suspend fun remote(
            record: GroupRecord,
            device: MemberSecrets,
        ): Remote? {
            val folder = folder(record) ?: return server(record, device)
            return FileLayout(folder, SyncBytes.toHex(device.did))
        }

        /** The group's WebDAV folder with the saved login, or null for a group elsewhere. */
        private suspend fun folder(record: GroupRecord): WebDavStore? {
            val url = record.webDavUrl ?: return null
            val login = credentials.webDav()?.takeIf { !it.refused } ?: throw StoreException.LoginRefused()
            return WebDavStore.connect(url, login.user, login.password, login.conditional)
        }

        /** When the group's store last heard from each device: its Flow server, or its WebDAV folder; null for a group with neither. */
        suspend fun seen(
            record: GroupRecord,
            device: MemberSecrets,
        ): Map<String, Long>? = folder(record)?.seen() ?: server(record, device)?.seen()

        suspend fun groupStore(
            record: GroupRecord,
            device: MemberSecrets,
        ): GroupStore = GroupStore(local, remote(record, device))

        /** A session on what this device holds, after copying the server's roster and keys. */
        suspend fun open(
            record: GroupRecord,
            device: MemberSecrets,
        ): Session {
            val store = groupStore(record, device)
            store.download(SyncBytes.toHex(device.did), record.serverCursor, objects = false)
            return Session.open(db, store, device)
        }

        /**
         * Whether the folder takes [login] and still holds the group. If so it replaces the saved one, whatever
         * was pending, and the change this device had under way.
         */
        suspend fun adoptLogin(login: StoreLogin): Boolean {
            val record = db.groups().group() ?: return false
            val folder = record.webDavUrl ?: return false
            val conditional = checkFolder(WebDavStore.connect(folder, login.user, login.password), record.groupId) ?: return false
            credentials.save(WebDavLogin(login.user, login.password, conditional))
            credentials.forgetPending()
            db.groups().forgetLoginChange()
            return true
        }

        /** The folder refused the login: tries the pending one once, and otherwise nothing more is sent until the user enters one. */
        private suspend fun onLoginRefused() {
            val login = credentials.webDav() ?: return
            if (login.refused) return
            val adopted = credentials.pending()?.let { pending -> runCatching { adoptLogin(pending) }.getOrDefault(false) } ?: false
            if (adopted) LinkedSyncWorker.syncSoon(context) else credentials.save(login.copy(refused = true))
        }

        /** The last sync was still running when the app stopped. */
        suspend fun lastRunUnfinished(): Boolean = withContext(Dispatchers.IO) { unfinished.exists() }

        /** [announce]: say what arrived, for a sync the user asked for; the others stay silent. */
        suspend fun syncNow(announce: Boolean = false): LastSync =
            running.withLock {
                active.value = true
                // A cancelled sync is not a failed one: it stops, and the next run picks up where it left off.
                var reachedStore = false
                var failure: Exception? = null
                val error =
                    try {
                        withContext(Dispatchers.IO) { unfinished.createNewFile() }
                        reachedStore = withContext(Dispatchers.Default) { run(announce) }
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Out of the group: a verified roster drops this device, or its server refuses it a token.
                        // Nothing more goes to a WebDAV server that refused the login until the user enters it again.
                        failure = e
                        when (e) {
                            is LinkedException.Removed -> reset.removed()
                            is LinkedException.RemovalUnconfirmed -> LinkedSyncWorker.cancel(context)
                            is StoreException.SignInRefused -> LinkedSyncWorker.cancel(context)
                            is StoreException.LoginRefused -> onLoginRefused()
                        }
                        e.linkedError()
                    } finally {
                        active.value = false
                        indicator.hide()
                        withContext(NonCancellable + Dispatchers.IO) { unfinished.delete() }
                    }
                // A local failure says nothing on screen; its cause is the only lead a report carries (#2674).
                val cause = failure?.takeIf { error == LinkedError.LOCAL || error == LinkedError.UNEXPECTED }
                error?.let { Log.w(TAG, "Linked-devices sync failed: $it", cause) }
                val now = System.currentTimeMillis()
                val group = db.groups().group()?.groupId
                if (reachedStore && group != null) lanMet.storeSynced(group, now)
                LastSync(now, error, group?.let { lanMet.syncedAt(it) }, unreadable).also { last.value = it }
            }

        private suspend fun export(collections: List<String> = SyncCollection.LINKED_SYNCABLE): Map<String, RecordPages> =
            applier.exportPages(collections, identity.hlcNode(), identity.newClock().now().encode())

        /** This device's own form of just the records [keys] names, by collection. */
        private suspend fun exportRecords(keys: Map<String, Set<String>>): Map<String, CollectionWire> =
            applier.exportPayload(keys.keys.toList(), identity.hlcNode(), identity.newClock().now().encode(), only = keys)

        /**
         * Uploads what changed in [link] here, exporting only the collections that can have changed: exporting
         * the whole library on every sync held tens of megabytes at once, several times a minute
         * while another device played.
         */
        private suspend fun push(
            session: Session,
            link: String,
            leftOut: Set<String>,
        ): Int {
            val lastSent = db.sent().lastSent(link).associate { it.collection to it.sentAt }
            val collections = collectionsToPush(sendable(leftOut), tables.unchanged(), lastSent, System.currentTimeMillis())
            val tracked = collections.filter { it in COLLECTION_TABLES }
            tables.exporting(tracked)
            return try {
                session.push(export(collections), link)
            } catch (e: Throwable) {
                tables.failed(tracked)
                throw e
            }
        }

        /** Syncs once, and says whether the group's server or WebDAV folder took part: a LAN group's sync only works on what this device holds. */
        private suspend fun run(announce: Boolean): Boolean {
            if (reset.leaveFailed.value != null) return false
            val record = db.groups().group() ?: return false
            val device = keys.load()
            val me = SyncBytes.toHex(device.did)
            val store = groupStore(record, device)
            // Without the server, what LAN peers brought is still merged; the server's part waits for the next run.
            val offline =
                try {
                    db.groups().setServerCursor(store.download(me, record.serverCursor, objects = true))
                    null
                } catch (e: StoreException.Network) {
                    e
                }
            val reading = if (offline == null) store else GroupStore(local, null)
            var session = Session.open(db, reading, device)
            if (session.removalPending) {
                // It needs the store to take the removal; what it read stays for this sync once that's done.
                if (offline != null) throw offline
                // A read that isn't finished doesn't remove: the next sync goes on from what it holds (spec/protocol.md, Recovery, step 6).
                if (store.cutShort) throw LinkedException.RestoreUnfinished()
                session =
                    finishRestore(session, device, { replacedWords.value = it }) {
                        store.download(me, record.serverCursor, objects = false)
                        Session.open(db, reading, device)
                    }
                if (session.removalPending) return false
            }
            val links = profiles.links(session) ?: return false
            // A device left: start the epoch it never receives before writing anything, then read the roster back (spec/protocol.md, Leaving).
            if (session.state.rotate && !session.state.recoveryDue && offline == null) {
                if (rotateEpoch(session, device)) db.snapshots().snapshotSoon()
                store.download(me, record.serverCursor, objects = false)
                session = Session.open(db, reading, device)
            }
            exchange(session, links, announce)
            if (offline != null) throw offline
            session.collectGarbage(links.mapTo(HashSet<String?>()) { it.link } + null)
            val uploaded = store.upload(me, db.groups().group()?.uploaded ?: 0)
            db.groups().setUploaded(uploaded.cursor)
            // The sync is done; a failed look for devices asking to join only waits for the next one.
            try {
                server(record, device)?.joinRequests()?.firstOrNull()?.let { NotificationHelper.showJoinRequest(context, it.name) }
            } catch (_: StoreException) {
            }
            // Everything else in this sync is done; the user still has to hear that the device's changes aren't going out.
            uploaded.refused?.let { throw it }
            return store.server != null
        }

        /**
         * Sends the running profile's changes when it syncs, then reads the linked profiles' batches: the running
         * profile's are applied, after what was kept for it, and the others' kept until their profile runs.
         */
        private suspend fun exchange(
            session: Session,
            links: List<ProfileLinkRow>,
            announce: Boolean,
        ) {
            val active = profiles.activeLink()
            val leftOut = leaving.current()
            var names: Map<String, DeviceMeta>? = null
            val hlc = identity.newClock().now().encode()
            val counts = mutableMapOf<String, Int>()
            var merged = 0L
            var named = 0L

            suspend fun apply(
                sender: String,
                read: List<IncomingBatch>,
            ) {
                // A collection this device leaves out is read and counts as consumed, but isn't merged.
                val batches = read.filterNot { it.collection in leftOut }
                if (batches.isEmpty()) return
                val meta = (names ?: deviceNames(session).also { names = it })[sender]
                applyBatches(db.sent(), checkNotNull(active), batches, System.currentTimeMillis(), ::exportRecords) { received ->
                    applier.applyPayload(PeerInfo(sender, meta?.name.orEmpty(), meta?.platform.orEmpty()), received, hlc, onceEach = false)
                    counts.merge(sender, received.values.sumOf { it.lines.size }, Int::plus)
                }
                merged += batches.sumOf { it.size.toLong() }
            }

            suspend fun route(read: Map<String, List<IncomingBatch>>) {
                for ((sender, all) in read) {
                    val (names, batches) = all.partition { it.link == null }
                    profiles.merge(names)
                    named += names.sumOf { it.size.toLong() }
                    val (here, elsewhere) = batches.partition { it.link == active }
                    elsewhere.forEach { kept.keep(checkNotNull(it.link), sender, it) }
                    if (here.isNotEmpty()) apply(sender, here)
                }
            }

            for (row in links.filterNot { it.caughtUp }) {
                if (session.startReading(row.link, ::route)) db.profiles().caughtUp(row.link)
            }
            // A collection taken back is read from each link's newest snapshot, as when a profile links to it, and sent
            // again only once that read is done (spec/protocol.md, Leaving collections out).
            val catchingUp = leaving.catchingUp()
            var started = true
            if (catchingUp.isNotEmpty() && db.profiles().reads().isEmpty()) {
                for (row in links) {
                    if (!session.startReading(row.link) { route(it.only(catchingUp)) }) started = false
                }
            }
            if (active != null) {
                while (true) {
                    val batch = kept.first(active) ?: break
                    apply(batch.sender, listOf(batch.batch))
                    kept.applied(batch)
                }
            }
            val pushed = (if (active != null) push(session, active, leftOut + catchingUp) else 0) + session.push(profiles.export(), null)
            var shown = pushed > 0 || merged > 0
            if (shown) indicator.show()
            // Each part is merged as it is read: a first sync of a large library held all of it at once (#2497).
            val pulled =
                session.pull(links.mapTo(HashSet<String?>()) { it.link } + null) { read ->
                    if (!shown && read.isNotEmpty()) indicator.show().also { shown = true }
                    route(read)
                }
            pulled.login?.let { credentials.savePending(it) }
            unreadable = stuck.note(pulled.discarded)
            session.finish(pulled)
            // Finishing the pull is what drops the reads it completed.
            if (catchingUp.isNotEmpty() && started && db.profiles().reads().isEmpty()) leaving.caughtUp(catchingUp)
            if (announce) {
                counts.filterValues { it > 0 }.forEach { (sender, changes) ->
                    arrivals.tryEmit(Received(names?.get(sender)?.name.orEmpty(), changes))
                }
            }
            val now = System.currentTimeMillis()
            db.snapshots().noteMerged("", named, now)
            if (db.snapshots().isDue("", now)) session.writeSnapshot(profiles.export(), null)
            if (active == null) return
            db.snapshots().noteMerged(active, merged, now)
            // A snapshot must hold every collection of the link, so a device that leaves some out writes none.
            if (leftOut.isEmpty() && db.snapshots().isDue(active, now) && holdsAll(active)) session.writeSnapshot(export(), active)
        }

        /** The batches of [collections] only. */
        private fun Map<String, List<IncomingBatch>>.only(collections: Set<String>) =
            mapValues { (_, batches) -> batches.filter { it.collection in collections } }

        /** Whether everything this device read of [link] is merged: nothing kept for it, nothing left to catch up. */
        private suspend fun holdsAll(link: String): Boolean = kept.count(link) == 0 && db.profiles().reads().none { it.link == link }

        private companion object {
            const val TAG = "LinkedSync"
            const val UNFINISHED_FILE = "linked_sync_running"
        }
    }
