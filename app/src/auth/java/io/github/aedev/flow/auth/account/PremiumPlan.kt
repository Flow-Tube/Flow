package io.github.aedev.flow.auth.account

import android.util.Log
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.player.error.PlayerDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** The plan last read for the account with the digest [account]. */
internal data class StoredPlan(
    val account: String,
    val premium: Boolean,
    val readAtMs: Long,
) {
    fun encode(): String = "$account|$premium|$readAtMs"

    fun isStale(nowMs: Long): Boolean = nowMs - readAtMs !in 0 until PLAN_FRESH_MS

    companion object {
        const val PLAN_FRESH_MS = 24 * 60 * 60_000L

        fun decode(text: String?): StoredPlan? {
            val parts = text?.split('|')?.takeIf { it.size == 3 } ?: return null
            return StoredPlan(parts[0], parts[1].toBooleanStrictOrNull() ?: return null, parts[2].toLongOrNull() ?: return null)
        }
    }
}

/**
 * Whether the signed-in account has Premium, known without a wait: read when the account changes and once a day, and kept
 * in between. An unanswered read keeps what was known; a menu that names no plan counts as not Premium.
 */
@Singleton
class PremiumPlan
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val known = MutableStateFlow<StoredPlan?>(null)
        private val reading = Mutex()

        @Volatile
        private var answersWithoutBetter = 0

        fun start() {
            scope.launch {
                accounts.state.map { (it as? SessionState.Active)?.session?.accountKey }.distinctUntilChanged().collectLatest { key ->
                    known.value = null
                    answersWithoutBetter = 0
                    if (key == null) return@collectLatest
                    known.value = StoredPlan.decode(settings.plan.first())?.takeIf { it.account == accountDigest(key) }
                    refreshWhenDue()
                    var tries = 0
                    while (known.value == null && tries < RETRY_WAITS_MS.size) {
                        delay(RETRY_WAITS_MS[tries++])
                        refreshWhenDue()
                    }
                }
            }
        }

        /** The menu said Premium for the account in use, and YouTube's answers have not contradicted it. */
        fun isPremium(): Boolean = isPremium(known.value) && answersWithoutBetter < ANSWERS_BEFORE_DOUBT

        private fun isPremium(plan: StoredPlan?): Boolean =
            plan?.premium == true && accounts.current?.accountKey?.let(::accountDigest) == plan.account

        val wantsFreshSongs: Flow<Boolean> = combine(known, settings.songsRefreshed) { plan, done -> !done && isPremium(plan) }

        suspend fun refreshWhenDue() {
            if (accounts.current != null && known.value?.isStale(System.currentTimeMillis()) != false) read()
        }

        internal suspend fun read(): AccountPlan? =
            reading.withLock {
                val key = accounts.current?.accountKey ?: return null
                val answer = accounts.readPlan() ?: return null
                if (accounts.current?.accountKey != key) return null
                val plan = StoredPlan(accountDigest(key), answer.plan == AccountPlan.PREMIUM, System.currentTimeMillis())
                note("account plan: ${answer.plan ?: "not named"}")
                answersWithoutBetter = 0
                settings.setPlan(plan.encode())
                known.value = plan
                answer.plan
            }

        /** Notes whether an answer for a song had the better streams a Premium account is offered. */
        fun onAnswer(hadBetter: Boolean) {
            if (hadBetter) {
                answersWithoutBetter = 0
            } else if (++answersWithoutBetter == ANSWERS_BEFORE_DOUBT) {
                note("no better audio in $ANSWERS_BEFORE_DOUBT answers in a row, not asking until the plan is read again")
            }
        }

        private fun note(message: String) {
            Log.i(TAG, message)
            PlayerDiagnostics.logInfo(TAG, message)
        }

        private companion object {
            const val TAG = "PremiumPlan"
            const val ANSWERS_BEFORE_DOUBT = 5

            /** Waits between the first tries for a new account, whose sign-in or start can meet a bad network. */
            val RETRY_WAITS_MS = listOf(15_000L, 60_000L, 180_000L)
        }
    }
