package io.github.aedev.flow.sync2.lan

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.sync.crypto.SyncBytes
import io.github.aedev.flow.sync.crypto.SyncCrypto
import io.github.aedev.flow.sync.qr.LocalNetworkAddress
import io.github.aedev.flow.sync.transport.SyncConnection
import io.github.aedev.flow.sync.transport.WsClient
import io.github.aedev.flow.sync.transport.WsServer
import io.github.aedev.flow.sync2.crypto.Purpose
import io.github.aedev.flow.sync2.crypto.lanTag
import io.github.aedev.flow.sync2.crypto.purposeKey
import io.github.aedev.flow.sync2.data.LanAddressRow
import io.github.aedev.flow.sync2.data.LinkedDatabase
import io.github.aedev.flow.sync2.data.observeEpoch
import io.github.aedev.flow.sync2.data.toEntries
import io.github.aedev.flow.sync2.device.DeviceKeys
import io.github.aedev.flow.sync2.engine.LinkedException
import io.github.aedev.flow.sync2.engine.Session
import io.github.aedev.flow.sync2.live.LiveChannel
import io.github.aedev.flow.sync2.live.LiveDevices
import io.github.aedev.flow.sync2.live.LiveTransport
import io.github.aedev.flow.sync2.live.startSessionLive
import io.github.aedev.flow.sync2.roster.replayRoster
import io.github.aedev.flow.sync2.service.AutoSync
import io.github.aedev.flow.sync2.service.LinkedSync
import io.github.aedev.flow.sync2.service.SyncTrigger
import io.github.aedev.flow.sync2.service.linkedError
import io.github.aedev.flow.sync2.store.GroupStore
import io.github.aedev.flow.sync2.store.LocalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

const val SESSION_PATH = "/flow-sync/2"

/** An address isn't dialed again sooner than this, unless it answered last time and a live message waits. */
private const val REDIAL_MS = 60_000L

/** A side that has heard nothing for this long takes the other's pull as done. */
private const val QUIET_MS = 3_000L

private const val CONNECT_TIMEOUT_MS = 3_000L
private const val ATTEMPT_MS = 30_000L

/** How long after Sync now the sessions it started still count as asked for. */
private const val ASKED_MS = ATTEMPT_MS

/** A device that leaves meets the others this long at most, so they pull its `leave` (spec/live.md, LAN groups). */
private const val FAREWELL_MS = 10_000L

private const val HOUR_S = 3_600L
private const val HOUR_MS = HOUR_S * 1_000
private const val FIRST_RETRY_MS = 5_000L
private const val LAST_RETRY_MS = 5 * 60_000L

/**
 * Syncs linked devices on the same network (spec/live.md, LAN transport), for LAN groups and groups
 * on a server alike: it serves sessions, advertises this device, finds the others over mDNS and at
 * the addresses of earlier sessions, and when two members meet each pulls what it lacks; the usual
 * sync then merges it.
 */
@Singleton
class LanSync
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val db: LinkedDatabase,
        private val keys: DeviceKeys,
        private val local: LocalStore,
        private val sync: LinkedSync,
        private val live: LiveChannel,
        private val devices: LiveDevices,
        private val autoSync: AutoSync,
        private val met: LanMet,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val open = ConcurrentHashMap.newKeySet<String>()
        private val seen = MutableStateFlow<Map<String, Long>>(emptyMap())
        private val dialed = ConcurrentHashMap<String, Long>()

        /** Asks the running session to dial every remembered member now, past the once-a-minute limit. */
        private val reachNow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** When the user last tapped Sync now. */
        @Volatile private var askedAt = 0L

        /** The mDNS names this device advertised, which it never dials. */
        private val names = ConcurrentHashMap.newKeySet<String>()
        private var running: Job? = null
        private var users = 0
        private var group: String? = null

        /** Devices of this group met on this network while this process runs, and when. */
        val nearby: StateFlow<Map<String, Long>> = seen.asStateFlow()

        /**
         * Serves the group this device is in, starting over when it joins another one, the epoch moves
         * on or the network changes. Runs until every [start] has had its [stop].
         */
        @Synchronized
        fun start() {
            users++
            if (running?.isActive == true) return
            Log.i(TAG, "LAN sync started")
            running =
                scope.launch {
                    try {
                        db
                            .groups()
                            .observeGroup()
                            .map { it?.groupId }
                            .distinctUntilChanged()
                            .collectLatest { id ->
                                if (id != group) forgetPeers(id)
                                if (id != null) {
                                    combine(db.groups().observeEpoch(), defaultNetwork(context)) { epoch, network -> epoch to network }
                                        .collectLatest { (epoch, network) -> if (epoch != null && network != null) keepServing() }
                                }
                            }
                    } finally {
                        devices.lanPeers { emptySet() }
                    }
                }
        }

        @Synchronized
        fun stop() {
            users = (users - 1).coerceAtLeast(0)
            if (users > 0) return
            running?.cancel()
            running = null
            Log.i(TAG, "LAN sync stopped")
        }

        /**
         * Dials every member remembered on this network now, for a sync the user asked for. Sync now only merged
         * what earlier sessions had pulled (#2789). The sessions it starts merge, even with automatic sync off.
         */
        @Synchronized
        fun reachNow() {
            askedAt = System.currentTimeMillis()
            if (running?.isActive == true) reachNow.tryEmit(Unit) else scope.launch { attempt() }
        }

        private fun asked() = System.currentTimeMillis() - askedAt < ASKED_MS

        /** A short look for other members, for a periodic attempt on Wi-Fi. */
        suspend fun attempt() {
            start()
            try {
                delay(ATTEMPT_MS)
            } finally {
                stop()
            }
        }

        /**
         * Brings the members this device can reach the `leave` it just appended, for up to 10 seconds,
         * before it forgets the group (spec/live.md, LAN groups). [session] is from before the leave.
         */
        suspend fun farewell(session: Session) {
            withTimeoutOrNull(FAREWELL_MS) {
                coroutineScope {
                    for (row in db.lan().addresses()) {
                        launch {
                            val connection = connect(row.address) ?: return@launch
                            try {
                                converse(connectLink(connection, session), session, serveOnly = true)
                                Log.i(TAG, "LAN farewell delivered")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "LAN farewell failed: ${e.linkedError()}")
                            } finally {
                                connection.close()
                            }
                        }
                    }
                }
            }
        }

        /** Where the [removed] devices last listened. Read before the removal, which makes this device forget them. */
        suspend fun addressesOf(removed: Collection<String>): List<LanAddressRow> = removalTargets(db.lan().addresses(), removed)

        /**
         * Brings the devices just removed, at [rows], the roster that removes them, for up to 10 seconds, so they
         * stop at once instead of on their next dial; the members left are dialed now (spec/live.md, LAN groups).
         * The removed devices lack the new epoch's key, and [dialLink] steps back to the one they still hold.
         */
        fun noticeRemoval(rows: List<LanAddressRow>) {
            reachNow.tryEmit(Unit)
            if (rows.isEmpty()) return
            scope.launch {
                val session = session() ?: return@launch
                withTimeoutOrNull(FAREWELL_MS) {
                    coroutineScope {
                        for (row in rows) launch { deliverRemoval(row, session) }
                    }
                }
            }
        }

        private suspend fun deliverRemoval(
            row: LanAddressRow,
            session: Session,
        ) {
            var link: LanLink? = null
            try {
                link = dialLink(session, null, removed = true) { connect(row.address) } ?: return
                converse(link, session, serveOnly = true)
                Log.i(TAG, "LAN removal delivered")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "LAN removal not delivered: ${e.linkedError()}")
            } finally {
                link?.close()
            }
        }

        private suspend fun session(): Session? {
            db.groups().group() ?: return null
            return open()
        }

        private suspend fun open(): Session = Session.openForLan(db, GroupStore(local, null), keys.load())

        /** Peers met in another group are no longer this device's. */
        private fun forgetPeers(id: String?) {
            group = id
            seen.value = emptyMap()
            dialed.clear()
            devices.lanPeers { emptySet() }
        }

        /** Serves afresh each hour, when the tag changes, and again after a failure, until cancelled. */
        private suspend fun keepServing() {
            var retry = FIRST_RETRY_MS
            while (true) {
                try {
                    withTimeoutOrNull(HOUR_MS - System.currentTimeMillis() % HOUR_MS) { serve() }
                    retry = FIRST_RETRY_MS
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "LAN sync stopped: ${e.linkedError()}")
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(LAST_RETRY_MS)
                }
            }
        }

        private suspend fun serve(): Nothing =
            coroutineScope {
                val session = open()
                val lanKey = purposeKey(session.currentKey(), session.group, session.state.epoch, Purpose.LAN)
                // Outside the socket's scope: closing a link cancels that scope, and the session still has to be noted.
                val greeter = LanGreeter { session() }
                val server =
                    WsServer(SESSION_PATH, MAX_LAN_FRAME) { connection ->
                        if (greeter.takes(connection)) launch { accept(connection, greeter) }
                    }
                val discovery = LanDiscovery(context)
                val name = "Flow-" + SyncBytes.toHex(SyncCrypto.randomBytes(2))
                names += name
                try {
                    val port = server.listenOnLastPort(context)
                    val now = System.currentTimeMillis() / 1000
                    discovery.advertise(name, port, lanTag(lanKey, now))
                    val tags = listOf(now - HOUR_S, now, now + HOUR_S).map { SyncBytes.toHex(lanTag(lanKey, it)) }.toSet()
                    discovery.discover(names) { host, peerPort, tag ->
                        val at = LocalNetworkAddress.urlHost(host)
                        if (tag in tags && LocalNetworkAddress.isLocal(host) && due("$at:$peerPort")) launch { dial(at, peerPort, port) }
                    }
                    Log.i(TAG, "LAN sync serving")
                    // On networks that drop multicast, members are only found where they listened last.
                    launch { reach(port, now = asked()) }
                    // Something to send: a live message, or objects this device wrote.
                    launch { live.envelopes.collect { reach(port, it) } }
                    launch { reachNow.collect { reach(port, now = true) } }
                    launch {
                        db
                            .groups()
                            .observeGroup()
                            .map { it?.ownSeq }
                            .distinctUntilChanged()
                            .drop(1)
                            .collect { reach(port) }
                    }
                    launch {
                        db.groups().observeRoster().collect { rows ->
                            if (rows.isNotEmpty()) db.lan().keepOnly(replayRoster(rows.toEntries()).members.keys.toList())
                        }
                    }
                    discovery.failed.await()
                    throw LinkedException.LanUnreachable()
                } finally {
                    discovery.stop()
                    server.stop()
                }
            }

        private fun due(address: String): Boolean = dialed[address]?.let { System.currentTimeMillis() - it >= REDIAL_MS } ?: true

        /**
         * Dials the members remembered from earlier sessions that have no session open now: each at
         * most once a minute, but whenever [envelope] waits for one whose address answered last.
         */
        private suspend fun CoroutineScope.reach(
            port: Int,
            envelope: ByteArray? = null,
            now: Boolean = false,
        ) {
            val reachable = devices.online.value
            for (row in db.lan().addresses()) {
                val address = row.address
                if (address !in open && (now || due(address) || (envelope != null && row.did in reachable))) {
                    launch { dial(row.host, row.port, port, envelope) }
                }
            }
        }

        /** A session with the member listening at [host] and [peerPort], which first brings it [envelope] when there is one. */
        private suspend fun dial(
            host: String,
            peerPort: Int,
            port: Int,
            envelope: ByteArray? = null,
        ) {
            val address = "$host:$peerPort"
            if (!open.add(address)) return
            dialed[address] = System.currentTimeMillis()
            try {
                val link = meetDialed(address, port, envelope)
                if (link != null) {
                    remember(link.peer, host, peerPort)
                } else {
                    val gone = db.lan().at(host, peerPort).toSet()
                    devices.lanPeers { it - gone }
                    Log.i(TAG, "LAN dial failed")
                }
            } finally {
                open.remove(address)
            }
        }

        private suspend fun connect(address: String): SyncConnection? =
            withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                runCatching { WsClient(OkHttpClient(), MAX_LAN_FRAME).connect("ws://$address$SESSION_PATH") }.getOrNull()
            }

        /** A member that dialed this one is remembered where its hello says it listens. */
        private suspend fun accept(
            connection: SyncConnection,
            greeter: LanGreeter,
        ) {
            val link = meet(connection, greeter) ?: return
            val host = connection.remoteHost
            val port = link.peerPort
            if (host != null && port != null) remember(link.peer, LocalNetworkAddress.urlHost(host), port)
        }

        private suspend fun remember(
            did: String,
            host: String,
            port: Int,
        ) {
            db.lan().save(LanAddressRow(did, host, port))
            devices.lanPeers { it + did }
        }

        /**
         * One session with the member that dialed this device over [connection]. Returns the closed link when it got that
         * far, or null for a device this one removed: it is only served the roster, and its address isn't kept.
         */
        private suspend fun meet(
            connection: SyncConnection,
            greeter: LanGreeter,
        ): LanLink? =
            try {
                greeter.greet(connection)?.let { (link, session) ->
                    if (link.peerRemoved) {
                        converse(link, session, serveOnly = true)
                        Log.i(TAG, "LAN session served the roster to a removed device")
                        null
                    } else {
                        talk(link, session, "LAN session accepted")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "LAN session failed: ${e.linkedError()}")
                null
            } finally {
                connection.close()
            }

        /** One session with the member at [address], naming the [port] this device listens on. Returns the closed link when it got that far. */
        private suspend fun meetDialed(
            address: String,
            port: Int,
            envelope: ByteArray?,
        ): LanLink? {
            var link: LanLink? = null
            try {
                val session = session() ?: return null
                link = dialLink(session, port) { connect(address) } ?: return null
                return talk(link, session, "LAN session dialed", envelope)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "LAN session failed: ${e.linkedError()}")
                return null
            } finally {
                link?.close()
            }
        }

        /** Both pull, live messages travel while it lasts, then the usual sync merges what arrived. */
        private suspend fun talk(
            link: LanLink,
            session: Session,
            said: String,
            envelope: ByteArray? = null,
        ): LanLink {
            converse(link, session, envelope = envelope)
            val at = System.currentTimeMillis()
            seen.update { it + (link.peer to at) }
            Log.i(TAG, said)
            val asked = asked()
            if (asked || autoSync.allows(SyncTrigger.LAN_MEETING)) {
                sync.syncNow(announce = asked)
                group?.let { met.met(it, link.peer, at) }
            }
            return link
        }

        /**
         * Answers the other member's requests until its pull is over. This device pulls too and sends
         * live messages on the session, unless it [serveOnly]: when it is leaving, or the other was removed.
         */
        private suspend fun converse(
            link: LanLink,
            session: Session,
            serveOnly: Boolean = false,
            envelope: ByteArray? = null,
        ) = coroutineScope {
            val peer = LanPeer(link, session, local) { live.receive(it) }
            val reader = peer.start(this)
            val detach =
                startSessionLive(
                    object : LiveTransport {
                        override suspend fun send(envelope: ByteArray) = peer.sendLive(envelope)
                    },
                    waiting = envelope,
                    attach = if (serveOnly) null else live::attach,
                )
            try {
                if (!serveOnly) peer.pull()
                peer.awaitQuiet(QUIET_MS)
            } finally {
                detach?.invoke()
            }
            link.close()
            reader.join()
        }

        private companion object {
            const val TAG = "LanSync"
        }
    }

private val LanAddressRow.address: String get() = "$host:$port"

/** The remembered addresses of the [removed] devices, each once. */
internal fun removalTargets(
    rows: List<LanAddressRow>,
    removed: Collection<String>,
): List<LanAddressRow> = rows.filter { it.did in removed }.distinctBy { it.address }
