package io.github.aedev.flow.player.stream

import android.os.SystemClock
import android.util.Log
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator
import io.github.aedev.flow.utils.cipher.PipePipeNsigDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A video's streams from [YouTubeClient.TV_TIZEN], the source that keeps serving a visitor GVS has
 * walled on the app clients (#921). Every format it returns is signed, so the signatures and `n`
 * parameters are solved against the player whose timestamp the request carried ([TizenSolvePolicy]),
 * and an answer with a pre-roll is held until GVS will serve it ([PrerollWait]). Null when any step
 * is unavailable; callers fall back to what they did before.
 */
internal object TizenStreamResolver {
    private const val TAG = "TizenStreams"
    private const val PLAYER_TIMEOUT_MS = 8_000L
    private const val LOCAL_PLAYER_WAIT_MS = 4_000L
    private const val LABEL = "TV_TIZEN"
    private const val SIGNED_LABEL = "TV_TIZEN signed"

    /**
     * @param failureReasons the ladder's list, so a refusal here counts toward its verdicts.
     * @param liveDetected set when TV_TIZEN refuses the video as a live broadcast, which it does
     *   for every live stream.
     * @param ageGate ask as the signed-in account, for a video every client refused for its age or for sign-in.
     */
    suspend fun resolve(
        videoId: String,
        failureReasons: MutableList<String>? = null,
        liveDetected: BooleanArray? = null,
        ageGate: Boolean = false,
    ): InnerTubeVideoStreamExtractor.VideoExtractionResult? =
        withContext(Dispatchers.IO) {
            val label = if (ageGate) SIGNED_LABEL else LABEL
            val refuse = { why: String -> fail(videoId, why, failureReasons, label) }
            val timestamp =
                when (val choice = TizenSolvePolicy.chooseTimestamp(remote = { remoteTimestamp() }, local = { localTimestamp() })) {
                    is TimestampChoice.Chosen -> choice
                    is TimestampChoice.None -> return@withContext refuse("not asked (${choice.reason})")
                }
            timestamp.remoteMiss?.let {
                PlayerDiagnostics.logWarning(TAG, "TV_TIZEN for $videoId asked with the local player's timestamp (latest-player $it)")
            }
            val response =
                withTimeoutOrNull(PLAYER_TIMEOUT_MS) {
                    YouTube
                        .player(
                            videoId,
                            client = YouTubeClient.TV_TIZEN,
                            signatureTimestamp = timestamp.value,
                            localeOverride = YouTubeLocale.EXTRACTION,
                            apiUrl = YouTubeClient.API_URL_YOUTUBE,
                            ageGate = ageGate,
                        ).getOrNull()
                } ?: return@withContext refuse("timeout or null response")
            val answeredAtMs = SystemClock.elapsedRealtime()
            if (LiveDetectionRules.refusedBroadcast(response.playabilityStatus.status, response.videoDetails?.isLive)) {
                liveDetected?.set(0, true)
                return@withContext refuse("live broadcast, ${response.playabilityStatus.status}")
            }
            if (response.playabilityStatus.status != "OK") {
                return@withContext refuse(PlayabilityVerdict.refusal(response.playabilityStatus, response.videoDetails != null))
            }
            val formats = response.streamingData?.adaptiveFormats.orEmpty()
            val playable = playableFormats(videoId, formats, decodePlan(timestamp.source))
            val video = playable.filter { !it.isAudio && it.height != null && it.width != null }
            val audio = playable.filter { it.isAudio }
            if (video.isEmpty() || audio.isEmpty()) {
                return@withContext refuse("${playable.size}/${formats.size} formats solved")
            }
            val prerollMs = PrerollWait.of(response.adPlacements)
            val waitMs = prerollMs - (SystemClock.elapsedRealtime() - answeredAtMs)
            val message =
                "$label streams for $videoId: ${video.size} video, ${audio.size} audio" +
                    if (prerollMs > 0) ", pre-roll wait ${waitMs.coerceAtLeast(0)}ms" else ""
            Log.w(TAG, message)
            PlayerDiagnostics.logWarning(TAG, message)
            if (waitMs > 0) delay(waitMs)
            InnerTubeVideoStreamExtractor.VideoExtractionResult(
                videoFormats = video,
                audioFormats = audio,
                playerResponse = response,
                usedClient = YouTubeClient.TV_TIZEN,
                sabrInfo = null,
            )
        }

    private suspend fun remoteTimestamp(): TimestampLookup =
        PipePipeNsigDecoder.signatureTimestamp()?.let { TimestampLookup.Found(it) }
            ?: TimestampLookup.Missing(PipePipeNsigDecoder.playerFetchFailure ?: "unavailable")

    private suspend fun localTimestamp(): TimestampLookup =
        withTimeoutOrNull(LOCAL_PLAYER_WAIT_MS) {
            CipherDeobfuscator.ensureSignatureTimestamp()?.let { TimestampLookup.Found(it) } ?: TimestampLookup.Missing("has none")
        } ?: TimestampLookup.Missing("timeout")

    private suspend fun decodePlan(source: TimestampSource): TizenDecodePlan =
        TizenSolvePolicy.decodePlan(
            source = source,
            remotePlayerId = PipePipeNsigDecoder.currentPlayerId(),
            localPlayerHash = withTimeoutOrNull(LOCAL_PLAYER_WAIT_MS) { CipherDeobfuscator.playerHash() },
        )

    private suspend fun playableFormats(
        videoId: String,
        formats: List<PlayerResponse.StreamingData.Format>,
        plan: TizenDecodePlan,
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
                "TV_TIZEN signatures unsolved for $videoId: ${signatures.size - solved.size}/${signatures.size}",
            )
        }
        val signed =
            formats.mapNotNull { format ->
                val cipher = ciphers[format] ?: return@mapNotNull format.takeIf { !it.url.isNullOrEmpty() }
                solved[cipher.signature]?.let { format.copy(url = cipher.signedUrl(it)) }
            }
        val solvedN = solveN(videoId, signed.mapNotNull { it.url }, plan)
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
                "TV_TIZEN n unsolved for $videoId: ${samples.size - solved.size}/${samples.size} (tried ${plan.order.joinToString()})",
            )
        }
        return solved
    }

    private fun fail(
        videoId: String,
        why: String,
        failureReasons: MutableList<String>?,
        label: String,
    ): InnerTubeVideoStreamExtractor.VideoExtractionResult? {
        failureReasons?.add("$label: $why")
        Log.w(TAG, "$label unavailable for $videoId: $why")
        PlayerDiagnostics.logWarning(TAG, "$label unavailable for $videoId: $why")
        return null
    }
}
