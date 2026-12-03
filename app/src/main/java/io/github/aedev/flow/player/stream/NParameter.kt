package io.github.aedev.flow.player.stream

import android.net.Uri
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator

/** Reading a stream URL's `n` (throttling) parameter and solving it with the local player script. */
internal object NParameter {
    private val N_PARAM_REGEX = Regex("""(?:^|[?&])n=([^&]+)""")

    fun extract(url: String): String? =
        try {
            Uri.parse(url).getQueryParameter("n")
        } catch (_: Exception) {
            N_PARAM_REGEX.find(url)?.groupValues?.getOrNull(1)
        }

    fun isTransformed(
        rawN: String,
        candidateUrl: String,
    ): Boolean {
        if (candidateUrl.isBlank()) return false
        val candidateN = extract(candidateUrl) ?: return candidateUrl != rawN
        return candidateN != rawN
    }

    /** The player script's own n function. Null when it could not transform [rawN]. */
    suspend fun localTransformOrNull(
        rawUrl: String,
        rawN: String,
    ): String? =
        CipherDeobfuscator
            .transformNParamInUrl(rawUrl)
            .takeIf { isTransformed(rawN, it) }
}
