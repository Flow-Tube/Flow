package io.github.aedev.flow.auth.session

import io.github.aedev.flow.auth.cookies.CookieJar
import kotlinx.serialization.Serializable

/**
 * One captured Google session, immutable. Every change produces a new snapshot with a higher [generation], so work
 * that started on an older snapshot can tell it is stale.
 */
@Serializable
data class AccountSession(
    val generation: Long,
    val cookies: CookieJar,
    /** `SESSION_INDEX`: which signed-in Google account of the browser session this is, sent as `X-Goog-AuthUser`. */
    val authUser: Int,
    /** The account's own visitor id. Never the anonymous one the stream ladder rotates. */
    val visitorData: String,
    val identity: Identity,
    val display: AccountDisplay = AccountDisplay(),
    val createdAtEpochSeconds: Long,
    val lastValidatedAtEpochSeconds: Long = 0,
) {
    override fun toString(): String = "AccountSession(generation=$generation, cookies=$cookies, authUser=$authUser, identity=$identity)"
}

@Serializable
data class AccountDisplay(
    val name: String = "",
    val handle: String? = null,
    val email: String? = null,
    val avatarUrl: String? = null,
    /** The `UC…` id of the channel the account acts as; null for an account without a channel. */
    val channelId: String? = null,
) {
    override fun toString(): String = "AccountDisplay(hasName=${name.isNotEmpty()})"
}

/**
 * Who the requests act as. [dataSyncId] is `DATASYNC_ID` as the page reports it: `<pageId>||<userId>` for a brand
 * channel, `<userId>||` or `||<userId>` for the personal one.
 */
@Serializable
data class Identity(
    val dataSyncId: String,
    /** The brand page id, kept only beside the [dataSyncId] it was resolved for, so it never pairs with another account. */
    val pageId: String? = null,
) {
    /** `context.user.onBehalfOfUser`: the first non-blank half of [dataSyncId]. */
    val onBehalfOfUser: String?
        get() {
            val before = dataSyncId.substringBefore("||")
            val after = dataSyncId.substringAfter("||", missingDelimiterValue = "")
            return before.ifBlank { after }.ifBlank { null }
        }

    override fun toString(): String = "Identity(brand=${pageId != null})"
}
