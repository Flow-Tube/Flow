package io.github.aedev.flow.data.account

import androidx.annotation.StringRes
import io.github.aedev.flow.innertube.pages.HomePage
import io.github.aedev.flow.innertube.pages.WebGridPage
import kotlinx.coroutines.flow.StateFlow

/** Where Home or Music home takes its content from: Flow's own, or the signed-in account's. */
enum class HomeSource {
    FLOW,
    ACCOUNT,
}

/**
 * The signed-in account's own Home and Music home, offered by a build with sign-in. Every other build binds none, so
 * the source choice never shows and both homes stay Flow's.
 */
interface AccountFeeds {
    @get:StringRes val homeLabel: Int

    @get:StringRes val musicHomeLabel: Int

    /** Changes whenever the account the feeds belong to does; null while nobody is signed in. */
    val accountKey: StateFlow<String?>

    suspend fun homePage(continuation: String?): Result<WebGridPage>

    /** The first page with [params] as a chip's filter, or with [continuation] the next one. */
    suspend fun musicHome(
        continuation: String?,
        params: String? = null,
    ): Result<HomePage>
}

/** Why an account feed could not be shown, as the message the fallback to Flow's own feed carries. */
class AccountFeedUnavailable(
    @param:StringRes val messageRes: Int,
) : Exception()
