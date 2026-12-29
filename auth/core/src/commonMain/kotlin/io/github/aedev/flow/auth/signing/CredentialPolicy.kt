package io.github.aedev.flow.auth.signing

/** Why a request is being made, when the endpoint alone does not say whether it needs the account. */
enum class CallPurpose {
    DEFAULT,

    /** A player request after an age or sign-in verdict, made by the age-gate resolver only. */
    AGE_GATE,

    /** A read of the account's own data that the endpoint does not reveal, such as one of its private playlists. */
    PERSONAL,

    /** A song's streams for an account that pays for better audio, asked of YouTube Music's web player only. */
    PREMIUM_AUDIO,
}

/** An InnerTube call as the signer sees it: the client, the host and the endpoint path after `youtubei/v1/`. */
data class InnerTubeCall(
    val clientName: String,
    val host: String,
    val endpoint: String,
    val browseId: String? = null,
    val purpose: CallPurpose = CallPurpose.DEFAULT,
)

/**
 * Which requests carry the account. Only the web clients are ever signed, and only for the account's own data, its
 * own actions, and the watch page state that depends on them. Streams, search, Shorts, live chat and every
 * Android-app, iOS or TV client stay anonymous, except a TV player request for an age-restricted video
 * ([CallPurpose.AGE_GATE]) and YouTube Music's for a paying account ([CallPurpose.PREMIUM_AUDIO]).
 */
object CredentialPolicy {
    private val SignableClients = setOf("WEB", "MWEB", "WEB_REMIX")
    private val SignableHosts = setOf("www.youtube.com", "m.youtube.com", "music.youtube.com")
    private val WatchPageClients = setOf("WEB", "MWEB")

    // TV serves an age-restricted video to a signed-in account with direct URLs, no PO token and no SABR session.
    private val AgeGateClients = setOf("TVHTML5")

    // FEmusic_home is not here: Flow's own music home reads it anonymously, and the YouTube Music home asks for the
    // account's copy explicitly (CallPurpose.PERSONAL), continuations included.
    private val PersonalBrowseIds =
        setOf(
            "FEwhat_to_watch",
            "FEsubscriptions",
            "FEhistory",
            "FElibrary",
            "FEchannels",
            "VLLL",
            "VLWL",
            "VLLM",
            "VLYS",
            "VLSE",
            "FEmusic_history",
        )
    private val PersonalBrowsePrefixes = listOf("FEmusic_liked_", "FEmusic_library_")

    // A playlist's song list is asked for by the playlist's own browse id, so it is judged as that page.
    private val PageEndpoints = setOf("browse", "get_playlist_filter_search_metadata")

    private val ActionEndpoints = setOf("browse/edit_playlist", "feedback", "dismissal/dismiss")
    private val ActionPrefixes = listOf("like/", "subscription/", "comment/", "playlist/", "history/", "account/")

    fun shouldSign(call: InnerTubeCall): Boolean {
        if (call.purpose == CallPurpose.AGE_GATE) {
            val client = call.clientName in SignableClients || (call.clientName in AgeGateClients && call.host == "www.youtube.com")
            return call.endpoint == "player" && call.host in SignableHosts && client
        }
        if (call.purpose == CallPurpose.PREMIUM_AUDIO) {
            return call.endpoint == "player" && call.clientName == "WEB_REMIX" && call.host == "music.youtube.com"
        }
        if (call.clientName !in SignableClients || call.host !in SignableHosts) return false
        return when {
            call.purpose == CallPurpose.PERSONAL -> true
            call.endpoint == "player" -> call.purpose == CallPurpose.AGE_GATE
            call.endpoint in PageEndpoints -> call.browseId?.let(::isPersonalBrowse) == true
            call.endpoint == "next" -> call.clientName in WatchPageClients
            call.endpoint in ActionEndpoints -> true
            else -> ActionPrefixes.any(call.endpoint::startsWith)
        }
    }

    private fun isPersonalBrowse(browseId: String): Boolean =
        browseId in PersonalBrowseIds || PersonalBrowsePrefixes.any(browseId::startsWith)

    /** The origin a signed request names and hashes. */
    fun originFor(host: String): String = "https://$host"
}
