package io.github.aedev.flow.auth.login

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What the YouTube page's `ytcfg` says about the signed-in session. */
internal data class PageIdentity(
    val loggedIn: Boolean,
    val visitorData: String?,
    val dataSyncId: String,
    val sessionIndex: Int,
)

internal object LoginCapture {
    const val START_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fwww.youtube.com%2F"
    const val COOKIE_URL = "https://www.youtube.com"

    /** Reads ytcfg on the page; the page itself decides nothing here, it only reports. */
    const val READ_IDENTITY_JS =
        "(function(){function g(k){try{if(window.ytcfg&&ytcfg.get)return ytcfg.get(k);" +
            "return window.yt&&yt.config_?yt.config_[k]:null}catch(e){return null}}" +
            "return JSON.stringify({l:g('LOGGED_IN'),v:g('VISITOR_DATA'),d:g('DATASYNC_ID'),s:g('SESSION_INDEX')})})()"

    private val YouTubeHosts = setOf("www.youtube.com", "m.youtube.com")

    /** Pages the login may move through. Other https hosts stay open until the account lands on YouTube, for SSO. */
    fun mayOpen(
        scheme: String?,
        host: String?,
    ): Boolean = scheme == "https" && !host.isNullOrEmpty()

    fun isYouTubePage(host: String?): Boolean = host in YouTubeHosts

    /** Parses what `evaluateJavascript` returned for [READ_IDENTITY_JS]: a JSON string holding a JSON object. */
    fun parseIdentity(evaluated: String?): PageIdentity? {
        if (evaluated.isNullOrBlank() || evaluated == "null") return null
        return runCatching {
            val inner = Json.parseToJsonElement(evaluated).jsonPrimitive.content
            val json: JsonObject = Json.parseToJsonElement(inner).jsonObject

            fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
            PageIdentity(
                loggedIn = (json["l"] as? JsonPrimitive)?.booleanOrNull == true,
                visitorData = text("v")?.takeIf(String::isNotBlank),
                dataSyncId = text("d").orEmpty(),
                sessionIndex = (json["s"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() } ?: 0,
            )
        }.getOrNull()
    }
}
