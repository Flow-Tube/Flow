package io.github.aedev.flow.auth.cookies

import kotlinx.serialization.Serializable

/**
 * The `.youtube.com` cookies of one signed-in Google session, by name. Values are kept verbatim; nothing here
 * ever logs them, so [toString] names the cookies and hides every value.
 */
@Serializable
class CookieJar(
    private val cookies: Map<String, String>,
) {
    val names: Set<String> get() = cookies.keys

    operator fun get(name: String): String? = cookies[name]

    fun isEmpty(): Boolean = cookies.isEmpty()

    /** The value YouTube's web client hashes: the first SAPISID variant that is present. */
    fun sapisid(): String? = SapisidNames.firstNotNullOfOrNull { name -> cookies[name]?.takeIf(String::isNotEmpty) }

    fun header(): String = cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }

    /**
     * This jar with the refreshed values from [setCookieHeaders], limited to [RefreshableNames]. A refresh never
     * adds a cookie the session did not have, and a deletion (an empty value or an expiry in the past) is ignored,
     * so a single odd response cannot sign the session out.
     */
    fun mergeRefreshed(setCookieHeaders: List<String>): CookieJar {
        val updates =
            setCookieHeaders
                .mapNotNull(::parseSetCookie)
                .filter { (name, value) -> name in RefreshableNames && name in cookies && value.isNotEmpty() }
        if (updates.isEmpty()) return this
        return CookieJar(cookies + updates)
    }

    override fun equals(other: Any?): Boolean = other is CookieJar && other.cookies == cookies

    override fun hashCode(): Int = cookies.hashCode()

    override fun toString(): String = "CookieJar(${cookies.keys.sorted().joinToString()})"

    companion object {
        private val SapisidNames = listOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

        /** Cookies YouTube rotates on its own responses. Everything else in the jar is fixed for the session. */
        val RefreshableNames =
            setOf("__Secure-1PSIDTS", "__Secure-3PSIDTS", "SIDCC", "__Secure-1PSIDCC", "__Secure-3PSIDCC")

        /** Parses a `Cookie:` header value, as a browser's cookie store reports it. */
        fun parse(header: String): CookieJar =
            CookieJar(
                header
                    .split(';')
                    .mapNotNull { part ->
                        val eq = part.indexOf('=')
                        if (eq <= 0) return@mapNotNull null
                        val name = part.substring(0, eq).trim()
                        val value = part.substring(eq + 1).trim()
                        if (name.isEmpty()) null else name to value
                    }.toMap(),
            )

        private fun parseSetCookie(header: String): Pair<String, String>? {
            val attributes = header.split(';').map(String::trim)
            val first = attributes.firstOrNull() ?: return null
            val eq = first.indexOf('=')
            if (eq <= 0) return null
            val expired =
                attributes.drop(1).any { attribute ->
                    attribute.startsWith("Max-Age=", ignoreCase = true) &&
                        (attribute.substringAfter('=').toLongOrNull() ?: 1) <= 0
                }
            if (expired) return null
            return first.substring(0, eq).trim() to first.substring(eq + 1).trim()
        }
    }
}
