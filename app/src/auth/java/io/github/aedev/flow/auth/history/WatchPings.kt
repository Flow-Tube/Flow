package io.github.aedev.flow.auth.history

import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale
import kotlin.random.Random

/** The two stats requests that put a watch in the account's history, built from the account's own player answer. */
internal object WatchPings {
    private val AllowedHosts = setOf("s.youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
    private const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val CPN_LENGTH = 16

    data class Tracking(
        val playbackUrl: String,
        val watchtimeUrl: String,
    )

    fun tracking(player: JsonObject): Tracking? {
        val tracking = player["playbackTracking"] as? JsonObject ?: return null

        fun base(key: String) = ((tracking[key] as? JsonObject)?.get("baseUrl") as? JsonPrimitive)?.contentOrNull
        return Tracking(base("videostatsPlaybackUrl") ?: return null, base("videostatsWatchtimeUrl") ?: return null)
    }

    /** A client playback nonce: one per watch, shared by its pings. */
    fun cpn(random: Random = Random.Default): String = String(CharArray(CPN_LENGTH) { CPN_ALPHABET[random.nextInt(CPN_ALPHABET.length)] })

    fun playback(
        baseUrl: String,
        cpn: String,
        client: YouTubeClient? = null,
    ): HttpUrl? =
        allowed(baseUrl)
            ?.newBuilder()
            ?.naming(client)
            ?.setQueryParameter("ver", "2")
            ?.setQueryParameter("cpn", cpn)
            ?.setQueryParameter("cmt", "0")
            ?.build()

    /**
     * The stretch from [fromSeconds] to [watchedSeconds] played; [elapsedSeconds] is how long the watch has been going in
     * real time, which YouTube needs before it keeps the place as where to resume. [paused] says playback stopped there.
     */
    fun watchtime(
        baseUrl: String,
        cpn: String,
        watchedSeconds: Double,
        client: YouTubeClient? = null,
        fromSeconds: Double = 0.0,
        elapsedSeconds: Double? = null,
        paused: Boolean = false,
    ): HttpUrl? {
        val seconds = seconds(watchedSeconds)
        return allowed(baseUrl)
            ?.newBuilder()
            ?.naming(client)
            ?.setQueryParameter("ver", "2")
            ?.setQueryParameter("cpn", cpn)
            ?.setQueryParameter("st", if (fromSeconds > 0.0) seconds(fromSeconds) else "0")
            ?.setQueryParameter("et", seconds)
            ?.setQueryParameter("cmt", seconds)
            ?.setQueryParameter("state", if (paused) "paused" else "playing")
            ?.apply { elapsedSeconds?.let { setQueryParameter("rt", seconds(it)) } }
            ?.build()
    }

    private fun seconds(value: Double) = String.format(Locale.ROOT, "%.3f", value)

    /**
     * Names YouTube's web player as the one that played, with what it adds to each ping: without these YouTube lists the
     * watch but keeps no place to go on from.
     */
    fun HttpUrl.asWebPlayer(locale: YouTubeLocale): HttpUrl =
        newBuilder()
            .naming(YouTubeClient.WEB)
            .setQueryParameter("cplayer", "UNIPLAYER")
            .setQueryParameter("fs", "0")
            .setQueryParameter("volume", "100")
            .setQueryParameter("muted", "0")
            .setQueryParameter("lact", LAST_ACTIVITY_MS)
            .setQueryParameter("rtn", queryParameter("rt") ?: "0")
            .setQueryParameter("hl", locale.hl)
            .setQueryParameter("cr", locale.gl)
            .build()

    private const val LAST_ACTIVITY_MS = "1000"

    /** Names the [client] the watch was played as, so YouTube Music's own history gets a song's play. */
    private fun HttpUrl.Builder.naming(client: YouTubeClient?): HttpUrl.Builder =
        if (client == null) {
            this
        } else {
            setQueryParameter("c", client.clientName).setQueryParameter("cver", client.clientVersion)
        }

    /** Only https stats URLs on YouTube's own hosts ever get the account's cookies. */
    private fun allowed(url: String): HttpUrl? = url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host in AllowedHosts }
}
