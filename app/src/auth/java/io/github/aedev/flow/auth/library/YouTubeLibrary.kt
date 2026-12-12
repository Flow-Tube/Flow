package io.github.aedev.flow.auth.library

import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.account.AccountFeedUnavailable
import io.github.aedev.flow.data.model.Playlist
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import javax.inject.Inject
import javax.inject.Singleton

/** One page of the account's playlists and the token for the next. */
data class LibraryPage(
    val playlists: List<Playlist>,
    val continuation: String?,
)

/** The account's YouTube playlists, its own and the ones it saved, read with the account. */
@Singleton
class YouTubeLibrary
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val signer: AuthRequestSigner,
    ) {
        suspend fun page(continuation: String?): Result<LibraryPage> {
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val session = accounts.current ?: return unavailable()
            val page =
                YouTube
                    .webGridBrowse(PLAYLISTS_BROWSE_ID, continuation, personal = true)
                    .getOrElse { return Result.failure(AccountFeedUnavailable(R.string.auth_library_failed)) }
            if (page.loggedOut) {
                accounts.expire(session.generation, ExpiryReason.SIGNED_OUT_RESPONSE)
                return Result.failure(AccountFeedUnavailable(R.string.auth_library_expired))
            }
            val playlists =
                page.items
                    .mapNotNull { (it as? FeedItem.PlaylistItem)?.playlist }
                    .filterNot { it.id in ACCOUNT_LISTS }
            signer.rememberPlaylists(session.accountKey, playlists.map(Playlist::id))
            return Result.success(LibraryPage(playlists, page.continuation))
        }

        private fun <T> unavailable(): Result<T> {
            val expired = accounts.state.value is SessionState.Expired
            return Result.failure(AccountFeedUnavailable(if (expired) R.string.auth_library_expired else R.string.auth_library_signed_out))
        }

        companion object {
            const val LIKED_ID = "LL"
            const val WATCH_LATER_ID = "WL"
            private const val PLAYLISTS_BROWSE_ID = "FEplaylist_aggregation"
            private val ACCOUNT_LISTS = setOf(LIKED_ID, WATCH_LATER_ID)
        }
    }
