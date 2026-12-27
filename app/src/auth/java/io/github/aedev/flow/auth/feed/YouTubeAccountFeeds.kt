package io.github.aedev.flow.auth.feed

import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.account.AccountFeedUnavailable
import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.HomePage
import io.github.aedev.flow.innertube.pages.WebGridPage
import io.github.aedev.flow.innertube.pages.reel.ReelSequencePage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The account's YouTube home and YouTube Music home, read with the account and nothing else. */
@Singleton
class YouTubeAccountFeeds
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val snapshots: AccountHomeSnapshots,
        private val feedback: HomeFeedback,
    ) : AccountFeeds {
        override val homeLabel: Int = R.string.auth_source_youtube
        override val musicHomeLabel: Int = R.string.auth_source_youtube_music

        override val accountKey: Flow<String?> =
            flow {
                accounts.awaitRestored()
                emitAll(accounts.state.map(::keyOf))
            }.distinctUntilChanged()

        override suspend fun currentAccountKey(): String? {
            accounts.awaitRestored()
            return keyOf(accounts.state.value)
        }

        override suspend fun homePage(continuation: String?): Result<WebGridPage> {
            val generation = activeGeneration() ?: return unavailable()
            val page =
                YouTube
                    .webGridBrowse(
                        HOME_BROWSE_ID,
                        continuation,
                        personal = true,
                        onBody = feedback::note,
                    ).getOrElse { return failed() }
            if (page.loggedOut) {
                accounts.expire(generation, ExpiryReason.SIGNED_OUT_RESPONSE)
                return Result.failure(AccountFeedUnavailable(R.string.auth_feed_expired))
            }
            return Result.success(page)
        }

        override suspend fun shortsPage(sequenceParams: String?): Result<ReelSequencePage> {
            activeGeneration() ?: return unavailable()
            return YouTube.personalShorts(sequenceParams).fold({ Result.success(it) }, { failed() })
        }

        override suspend fun musicHome(
            continuation: String?,
            params: String?,
        ): Result<HomePage> {
            activeGeneration() ?: return unavailable()
            return YouTube.home(continuation = continuation, params = params, personal = true).fold({ Result.success(it) }, { failed() })
        }

        override suspend fun musicBrowse(
            browseId: String,
            params: String?,
        ): Result<HomePage> {
            activeGeneration() ?: return unavailable()
            return YouTube.home(browseId = browseId, params = params, personal = true).fold({ Result.success(it) }, { failed() })
        }

        override suspend fun savedMusicHome(): String? = currentAccountKey()?.let { snapshots.read(it) }

        override suspend fun saveMusicHome(snapshot: String) {
            currentAccountKey()?.let { snapshots.write(it, snapshot) }
        }

        private suspend fun activeGeneration(): Long? {
            accounts.ensureRestoring()
            accounts.awaitRestored()
            return accounts.current?.generation
        }

        private fun <T> unavailable(): Result<T> {
            val message = if (accounts.state.value is SessionState.Expired) R.string.auth_feed_expired else R.string.auth_feed_signed_out
            return Result.failure(AccountFeedUnavailable(message))
        }

        private fun keyOf(state: SessionState): String? = (state as? SessionState.Active)?.session?.accountKey

        private fun <T> failed(): Result<T> = Result.failure(AccountFeedUnavailable(R.string.auth_feed_failed))

        private companion object {
            const val HOME_BROWSE_ID = "FEwhat_to_watch"
        }
    }
