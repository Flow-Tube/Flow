package io.github.aedev.flow.player.stream

import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator
import io.github.aedev.flow.utils.cipher.PipePipeNsigDecoder

/** Gives formats urls that play: their signatures and `n` parameters solved as a [TizenDecodePlan] says. Unsolved ones are dropped. */
internal object StreamUrlSolver {
    private const val TAG = "StreamUrlSolver"

    suspend fun playable(
        videoId: String,
        formats: List<PlayerResponse.StreamingData.Format>,
        plan: TizenDecodePlan,
        label: String,
    ): List<PlayerResponse.StreamingData.Format> {
        val ciphers = formats.associateWith { SignatureCipher.parse(it.signatureCipher ?: it.cipher) }
        val signatures = ciphers.values.mapNotNull { it?.signature }.distinct()
        val solved =
            TizenSolvePolicy.solveInOrder(
                challenges = signatures,
                order = plan.order,
                local = { CipherDeobfuscator.deobfuscateSignature(it) },
                remote = { PipePipeNsigDecoder.decodeSignatures(it, plan.remotePlayerId) },
            )
        if (solved.size < signatures.size) {
            PlayerDiagnostics.logWarning(
                TAG,
                "$label signatures unsolved for $videoId: ${signatures.size - solved.size}/${signatures.size}",
            )
        }
        val signed =
            formats.mapNotNull { format ->
                val cipher = ciphers[format] ?: return@mapNotNull format.takeIf { !it.url.isNullOrEmpty() }
                solved[cipher.signature]?.let { format.copy(url = cipher.signedUrl(it)) }
            }
        val solvedN = solveN(videoId, signed.mapNotNull { it.url }, plan, label)
        return signed.mapNotNull { format ->
            val url = format.url ?: return@mapNotNull null
            val n = PipePipeNsigDecoder.rawN(url) ?: return@mapNotNull format
            solvedN[n]?.let { format.copy(url = PipePipeNsigDecoder.replaceNParam(url, it)) }
        }
    }

    /** Each distinct `n` in [urls], solved in [TizenDecodePlan.nOrder]; unsolved ones are absent. */
    private suspend fun solveN(
        videoId: String,
        urls: List<String>,
        plan: TizenDecodePlan,
        label: String,
    ): Map<String, String> {
        val samples = urls.mapNotNull { url -> PipePipeNsigDecoder.rawN(url)?.let { it to url } }.toMap()
        val solved =
            TizenSolvePolicy.solveInOrder(
                challenges = samples.keys,
                order = plan.order,
                local = { n -> NParameter.localTransformOrNull(samples.getValue(n), n)?.let(PipePipeNsigDecoder::rawN) },
                remote = { PipePipeNsigDecoder.decodeNParams(it, plan.remotePlayerId) },
            )
        if (solved.size < samples.size) {
            PlayerDiagnostics.logWarning(
                TAG,
                "$label n unsolved for $videoId: ${samples.size - solved.size}/${samples.size} (tried ${plan.order.joinToString()})",
            )
        }
        return solved
    }
}
