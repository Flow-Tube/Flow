package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.expiry.ExpiryDetector
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.signing.CredentialPolicy
import io.github.aedev.flow.auth.signing.InnerTubeCall
import io.github.aedev.flow.auth.signing.sapisidHash
import io.github.aedev.flow.auth.signing.signCall
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SignedResult {
    data class Ok(
        val body: JsonObject,
        val setCookies: List<String>,
    ) : SignedResult

    data class Expired(
        val reason: ExpiryReason,
    ) : SignedResult

    /** The policy keeps this call anonymous, or the session cannot sign. Never sent. */
    data object NotSigned : SignedResult

    data class Failed(
        val status: Int?,
    ) : SignedResult
}

/** Signed InnerTube calls the auth build makes on its own: account reads and the user's own actions. */
@Singleton
class SignedWebRequests
    @Inject
    constructor(
        http: OkHttpClient,
    ) {
        private val noRedirects =
            http
                .newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()

        suspend fun post(
            session: AccountSession,
            host: String,
            endpoint: String,
            client: YouTubeClient = YouTubeClient.WEB,
            fields: JsonObject = JsonObject(emptyMap()),
            purpose: CallPurpose = CallPurpose.DEFAULT,
            asChannel: Boolean = true,
        ): SignedResult =
            withContext(PerformanceDispatcher.networkIO) {
                val signed =
                    signCall(
                        session,
                        InnerTubeCall(client.clientName, host, endpoint, purpose = purpose),
                        System.currentTimeMillis() / 1000,
                    )
                        ?: return@withContext SignedResult.NotSigned
                val context = client.toContext(YouTube.locale, signed.visitorData, signed.onBehalfOfUser.takeIf { asChannel })
                val body =
                    buildJsonObject {
                        put("context", BodyJson.encodeToJsonElement(context))
                        fields.forEach { (key, value) -> put(key, value) }
                    }
                val request =
                    Request
                        .Builder()
                        .url("https://$host/youtubei/v1/$endpoint?prettyPrint=false")
                        .post(body.toString().toRequestBody(JSON))
                        .header("X-YouTube-Client-Name", client.clientId)
                        .header("X-YouTube-Client-Version", client.clientVersion)
                        .header("User-Agent", client.userAgent)
                        .header("Referer", "https://$host/")
                        .apply {
                            signed.headers.forEach { (name, value) -> if (asChannel || name != PAGE_ID_HEADER) header(name, value) }
                        }.build()
                runCatching {
                    noRedirects.newCall(request).execute().use { response ->
                        ExpiryDetector.fromStatus(response.code)?.let { return@use SignedResult.Expired(it) }
                        if (!response.isSuccessful) return@use SignedResult.Failed(response.code)
                        val json = BodyJson.parseToJsonElement(response.body.string()).jsonObject
                        ExpiryDetector.fromBody(json)?.let { return@use SignedResult.Expired(it) }
                        SignedResult.Ok(json, response.headers("Set-Cookie"))
                    }
                }.getOrElse { SignedResult.Failed(null) }
            }

        /**
         * A GET to a stats URL the caller has checked, as the session's account and channel; null when the network
         * failed. A [music] play is sent as YouTube Music's web player sends it, so it lands in YouTube Music's history.
         */
        suspend fun ping(
            session: AccountSession,
            url: HttpUrl,
            videoId: String,
            music: Boolean = false,
        ): Boolean? =
            withContext(PerformanceDispatcher.networkIO) {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .apply {
                            pingHeaders(session, videoId, music, System.currentTimeMillis() / 1000)
                                .forEach { (name, value) -> header(name, value) }
                        }.build()
                runCatching { noRedirects.newCall(request).execute().use { it.isSuccessful } }.getOrNull()
            }

        private companion object {
            const val PAGE_ID_HEADER = "X-Goog-PageId"
            val JSON = "application/json".toMediaType()
            val BodyJson =
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                    encodeDefaults = true
                }
        }
    }

/** What says whose play a stats ping is: without the account number and the channel, YouTube files it under the first one. */
internal fun pingHeaders(
    session: AccountSession,
    videoId: String,
    music: Boolean,
    epochSeconds: Long,
): Map<String, String> {
    val origin = CredentialPolicy.originFor(if (music) YouTubeAccounts.MUSIC_HOST else YouTubeAccounts.WEB_HOST)
    return buildMap {
        put("Cookie", session.cookies.header())
        put("User-Agent", (if (music) YouTubeClient.WEB_REMIX else YouTubeClient.WEB).userAgent)
        put("Referer", if (music) "$origin/" else "$origin/watch?v=$videoId")
        put("Origin", origin)
        put("X-Goog-AuthUser", session.authUser.toString())
        put("X-Goog-Visitor-Id", session.visitorData)
        session.identity.pageId?.let { put("X-Goog-PageId", it) }
        sapisidHash(session.cookies, origin, epochSeconds)?.let { put("Authorization", it) }
    }
}
