package io.github.aedev.flow.utils.potoken

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What the youtube.com home page hands its own player for attestation: the BotGuard challenge it
 * embeds (`window.ytAtN`), the visitor it was served for, its EVENT_ID and which value its
 * experiment flags bind the PO token to. A token minted from this is attested by GVS for the whole
 * of a WEB SABR session, where one from the jnn Create challenge stays pending and is cut at a
 * minute. Ported from PipePipe's YoutubePageAttestationBootstrap (GPL-3.0),
 * see https://github.com/InfinityLoop1308/PipePipeClient.
 */
data class PageBootstrap(
    val visitorData: String,
    val clientVersion: String,
    val eventId: String,
    val binding: Binding,
    val program: String,
    val globalName: String,
    val interpreterJavascript: String?,
    val interpreterUrl: String?,
    val origin: String = "https://www.youtube.com",
) {
    enum class Binding { CONTENT, SESSION, NONE }

    /** The challenge in the shape po_token.html's runBotGuard takes. */
    fun challengeJson(interpreter: String): String =
        JsonObject(
            mapOf(
                "interpreterJavascript" to
                    JsonObject(mapOf("privateDoNotAccessOrElseSafeScriptWrappedValue" to JsonPrimitive(interpreter))),
                "program" to JsonPrimitive(program),
                "globalName" to JsonPrimitive(globalName),
            ),
        ).toString()

    companion object {
        private const val YTCFG = "ytcfg.set"
        private const val AT_N = "window.ytAtN"
        private val R_PROPERTY = Regex("""['"]R['"]\s*:\s*(['"])""")

        fun parse(
            html: String,
            clientName: String = "WEB",
            watchConfigId: String = "WEB_PLAYER_CONTEXT_CONFIG_ID_KEVLAR_WATCH",
        ): PageBootstrap {
            val challengeCall =
                objectCalls(html, AT_N).firstNotNullOfOrNull { (start, arg) -> challenge(arg)?.let { start to it } }
                    ?: error("home page has no ytAtN challenge")
            val configs =
                objectCalls(html, YTCFG)
                    .filter { it.first < challengeCall.first }
                    .mapNotNull { runCatching { Json.parseToJsonElement(it.second).jsonObject }.getOrNull() }
            val clientConfig = configs.lastOrNull { "INNERTUBE_CONTEXT" in it } ?: error("home page has no INNERTUBE_CONTEXT")
            val eventId = configs.mapNotNull { it.string("EVENT_ID") }.lastOrNull() ?: error("home page has no EVENT_ID")
            val visitorData =
                (clientConfig.string("EOM_VISITOR_DATA") ?: clientConfig.string("VISITOR_DATA"))
                    ?.replace("%3D", "=", ignoreCase = true)
                    ?: error("home page has no visitor data")
            val client =
                clientConfig["INNERTUBE_CONTEXT"]?.jsonObject?.get("client")?.jsonObject
                    ?: error("home page has no client context")
            require(client.string("clientName") == clientName) { "home page client is ${client.string("clientName")}" }
            val clientVersion = client.string("clientVersion") ?: error("home page has no client version")
            val watch =
                clientConfig["WEB_PLAYER_CONTEXT_CONFIGS"]
                    ?.jsonObject
                    ?.get(watchConfigId)
                    ?.jsonObject
            val flags =
                watch?.string("serializedExperimentFlags").orEmpty().split('&').associate {
                    val eq = it.indexOf('=')
                    if (eq < 0) it to "true" else it.substring(0, eq) to it.substring(eq + 1)
                }
            val binding =
                when {
                    flags["html5_generate_content_po_token"] == "true" -> Binding.CONTENT
                    flags["html5_generate_session_po_token"] == "true" -> Binding.SESSION
                    watch == null -> Binding.CONTENT
                    else -> Binding.NONE
                }
            val c = challengeCall.second
            return PageBootstrap(visitorData, clientVersion, eventId, binding, c[0]!!, c[1]!!, c[2], c[3])
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

        /** program, globalName, interpreter JS, interpreter URL. */
        private fun challenge(argument: String): List<String?>? {
            val property = R_PROPERTY.find(argument) ?: return null
            val raw =
                runCatching { decodeJsString(argument, property.range.last + 1, property.groupValues[1].single()) }.getOrNull()
                    ?: return null
            val bg = runCatching { Json.parseToJsonElement(raw).jsonObject["bgChallenge"]?.jsonObject }.getOrNull() ?: return null
            val js = bg["interpreterJavascript"]?.jsonObject?.string("privateDoNotAccessOrElseSafeScriptWrappedValue")
            val url =
                bg["interpreterUrl"]?.jsonObject?.string("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue")?.let {
                    if (it.startsWith("//")) "https:$it" else it
                }
            val program = bg["program"]?.jsonPrimitive?.contentOrNull ?: return null
            val globalName = bg["globalName"]?.jsonPrimitive?.contentOrNull ?: return null
            if (js == null && url == null) return null
            return listOf(program, globalName, js, url)
        }

        private fun objectCalls(
            source: String,
            callee: String,
        ): List<Pair<Int, String>> {
            val calls = mutableListOf<Pair<Int, String>>()
            var from = 0
            while (true) {
                val start = source.indexOf(callee, from)
                if (start < 0) return calls
                var i = start + callee.length
                while (i < source.length && source[i].isWhitespace()) i++
                if (i >= source.length || source[i] != '(') {
                    from = start + callee.length
                    continue
                }
                i++
                while (i < source.length && source[i].isWhitespace()) i++
                if (i >= source.length || source[i] != '{') {
                    from = i
                    continue
                }
                val end = objectEnd(source, i)
                if (end < 0) {
                    from = i + 1
                    continue
                }
                calls += start to source.substring(i, end + 1)
                from = end + 1
            }
        }

        private fun objectEnd(
            source: String,
            start: Int,
        ): Int {
            var depth = 0
            var quote = '\u0000'
            var escaped = false
            for (i in start until source.length) {
                val ch = source[i]
                if (quote != '\u0000') {
                    when {
                        escaped -> escaped = false
                        ch == '\\' -> escaped = true
                        ch == quote -> quote = '\u0000'
                    }
                    continue
                }
                when (ch) {
                    '\'', '"' -> quote = ch
                    '{' -> depth++
                    '}' -> if (--depth == 0) return i
                }
            }
            return -1
        }

        private fun decodeJsString(
            source: String,
            start: Int,
            quote: Char,
        ): String {
            val out = StringBuilder()
            var i = start
            while (i < source.length) {
                val ch = source[i++]
                if (ch == quote) return out.toString()
                if (ch != '\\') {
                    out.append(ch)
                    continue
                }
                when (val e = source[i++]) {
                    'b' -> {
                        out.append('\b')
                    }

                    'f' -> {
                        out.append('\u000C')
                    }

                    'n' -> {
                        out.append('\n')
                    }

                    'r' -> {
                        out.append('\r')
                    }

                    't' -> {
                        out.append('\t')
                    }

                    'v' -> {
                        out.append('\u000B')
                    }

                    'x' -> {
                        out.append(source.substring(i, i + 2).toInt(16).toChar())
                        i += 2
                    }

                    'u' -> {
                        out.append(source.substring(i, i + 4).toInt(16).toChar())
                        i += 4
                    }

                    '\n' -> {
                        Unit
                    }

                    else -> {
                        out.append(e)
                    }
                }
            }
            error("unterminated JS string")
        }
    }
}
