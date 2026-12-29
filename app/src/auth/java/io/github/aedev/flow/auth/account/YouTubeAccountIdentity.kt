package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.account.AccountIdentity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** The channel the signed-in account acts as, read from the account menu. */
@Singleton
class YouTubeAccountIdentity
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) : AccountIdentity {
        private val asked = AtomicBoolean(false)

        override val ownChannelId: Flow<String?> =
            accounts.state
                .onStart { accounts.awaitRestored() }
                .map { state ->
                    val session = (state as? SessionState.Active)?.session ?: return@map null
                    // Sessions saved before the id was kept have none until the menu is read once more.
                    if (session.display.channelId == null && asked.compareAndSet(false, true)) accounts.refreshDisplay()
                    session.display.channelId
                }.distinctUntilChanged()
    }
