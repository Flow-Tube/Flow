package io.github.aedev.flow.data.account

import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.util.Optional
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Makes a change to Flow's own Watch later on the signed-in account's too, in the background and in the order the
 * changes were made. Builds without sign-in bind no [AccountPlaylists], and then it does nothing.
 */
@Singleton
class AccountWatchLater
    @Inject
    constructor(
        @ApplicationScope private val scope: CoroutineScope,
        accountPlaylists: Optional<AccountPlaylists>,
    ) {
        private val account = accountPlaylists.orElse(null)

        /** Whether this build can sign in, so the list may show videos only the account has. */
        val mayHoldMore: Boolean get() = account != null

        private val edits = Channel<Edit>(Channel.UNLIMITED)
        private val started = AtomicBoolean(false)

        /** Videos this run of the app took out of the account's Watch later, which an Undo may put back. */
        private val takenOut = HashSet<String>()

        /** Videos taken out while YouTube could not say whether it held them. */
        private val maybeTakenOut = HashSet<String>()

        /** Videos this run saved there, which YouTube can take a while to list. */
        private val savedHere = HashSet<String>()

        private class Edit(
            val videoIds: Collection<String>,
            val saved: Boolean,
            val onlyTakenOut: Boolean,
        )

        fun set(
            videoIds: Collection<String>,
            saved: Boolean,
        ) = send(Edit(videoIds, saved, onlyTakenOut = false))

        /** Saves again on the account those of [videoIds] that [set] took out of it, for an Undo. */
        fun putBack(videoIds: Collection<String>) = send(Edit(videoIds, saved = true, onlyTakenOut = true))

        private fun send(edit: Edit) {
            val account = account ?: return
            if (edit.videoIds.isEmpty()) return
            if (started.compareAndSet(false, true)) scope.launch { for (next in edits) apply(account, next) }
            edits.trySend(edit)
        }

        private suspend fun apply(
            account: AccountPlaylists,
            edit: Edit,
        ) {
            edit.videoIds.forEach { videoId ->
                if (edit.onlyTakenOut && videoId !in takenOut) {
                    // Nothing to put back while the removal itself still waits for the network: it is not sent at all.
                    if (maybeTakenOut.remove(videoId)) runCatching { account.withdrawRemoval(WATCH_LATER_ID, videoId) }
                    return@forEach
                }
                // YouTube answers a removal of a video it never held as done, so only one it held may come back with Undo.
                val held = if (edit.saved) null else runCatching { account.holds(WATCH_LATER_ID, videoId) }.getOrNull()
                val done = runCatching { account.setSaved(WATCH_LATER_ID, videoId, edit.saved) }.getOrDefault(false)
                when {
                    !done -> {}

                    edit.saved -> {
                        takenOut.remove(videoId)
                        maybeTakenOut.remove(videoId)
                        savedHere.add(videoId)
                    }

                    else -> {
                        if (held == true || videoId in savedHere) {
                            takenOut.add(videoId)
                        } else if (held == null) {
                            maybeTakenOut.add(videoId)
                        }
                        savedHere.remove(videoId)
                    }
                }
            }
        }

        private companion object {
            const val WATCH_LATER_ID = "WL"
        }
    }
