package io.github.aedev.flow.auth.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.sapisidHash
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject

/**
 * Debug builds only: sends one InnerTube request as the signed-in account, with any client, and writes the answer to
 * `files/probe/<name>.json` for `adb shell run-as … cat`. Reachable only from adb, which holds DUMP.
 *
 * `am broadcast -n <pkg>/io.github.aedev.flow.auth.probe.SignedProbeReceiver --es name home --es endpoint browse
 *   --es body64 <base64 json fields> [--es client WEB|MWEB|WEB_REMIX|ANDROID|IOS] [--es host www.youtube.com]
 *   [--ez signed true] [--ez asChannel true]`
 */
@AndroidEntryPoint
class SignedProbeReceiver : BroadcastReceiver() {
    @Inject lateinit var accounts: YouTubeAccounts

    @Inject lateinit var http: OkHttpClient

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val name = intent.getStringExtra("name") ?: "probe"
            val out = File(context.filesDir, "probe").apply { mkdirs() }.resolve("$name.json")
            runCatching { probe(intent) }
                .onSuccess { (status, body) ->
                    out.writeText(body)
                    Log.i(TAG, "$name -> HTTP $status, ${body.length} chars")
                }.onFailure {
                    out.writeText("""{"probeError":${Json.encodeToString(it.toString())}}""")
                    Log.e(TAG, "$name failed", it)
                }
            pending.finish()
        }
    }

    private suspend fun probe(intent: Intent): Pair<Int, String> {
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val session = accounts.current
        val signed = intent.getBooleanExtra("signed", true)
        val asChannel = intent.getBooleanExtra("asChannel", true)
        val client = clientNamed(intent.getStringExtra("client") ?: "WEB")
        val host = intent.getStringExtra("host") ?: YouTubeAccounts.WEB_HOST
        val endpoint = intent.getStringExtra("endpoint") ?: "browse"
        val fields =
            intent
                .getStringExtra("body64")
                ?.let { Json.parseToJsonElement(String(Base64.decode(it, Base64.DEFAULT))).jsonObject }
                ?: JsonObject(emptyMap())
        val visitorData = if (signed && session != null) session.visitorData else YouTube.visitorData
        val onBehalf = session?.identity?.onBehalfOfUser.takeIf { signed && asChannel }
        val body =
            buildJsonObject {
                put("context", ContextJson.encodeToJsonElement(client.toContext(YouTube.locale, visitorData, onBehalf)))
                fields.forEach { (key, value) -> put(key, value) }
            }
        val request =
            Request
                .Builder()
                .url("https://$host/youtubei/v1/$endpoint?prettyPrint=false")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("X-YouTube-Client-Name", client.clientId)
                .header("X-YouTube-Client-Version", client.clientVersion)
                .header("User-Agent", client.userAgent)
                .apply {
                    if (host.endsWith("youtube.com")) header("Referer", "https://$host/")
                    if (signed && session != null) {
                        val origin = "https://${if (host.endsWith("youtube.com")) host else YouTubeAccounts.WEB_HOST}"
                        header("Cookie", session.cookies.header())
                        sapisidHash(session.cookies, origin, System.currentTimeMillis() / 1000)?.let { header("Authorization", it) }
                        header("X-Goog-AuthUser", session.authUser.toString())
                        header("X-Origin", origin)
                        header("X-Goog-Visitor-Id", session.visitorData)
                        if (asChannel) session.identity.pageId?.let { header("X-Goog-PageId", it) }
                    }
                }.build()
        return http.newCall(request).execute().use { it.code to it.body.string() }
    }

    private fun clientNamed(name: String): YouTubeClient =
        when (name) {
            "MWEB" -> YouTubeClient.MWEB
            "WEB_REMIX" -> YouTubeClient.WEB_REMIX
            "ANDROID" -> YouTubeClient.ANDROID
            "IOS" -> YouTubeClient.IOS
            else -> YouTubeClient.WEB
        }

    private companion object {
        const val TAG = "SignedProbe"
        val ContextJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            }
    }
}
