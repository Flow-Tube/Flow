package io.github.aedev.flow.auth.session

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The persisted form: the session and whether YouTube had already ended it. */
@Serializable
data class StoredSession(
    val session: AccountSession,
    val expiredReason: ExpiryReason? = null,
) {
    fun encode(): String = StoreJson.encodeToString(serializer(), this)

    companion object {
        private val StoreJson = Json { ignoreUnknownKeys = true }

        fun decode(text: String): StoredSession? = runCatching { StoreJson.decodeFromString(serializer(), text) }.getOrNull()
    }
}
