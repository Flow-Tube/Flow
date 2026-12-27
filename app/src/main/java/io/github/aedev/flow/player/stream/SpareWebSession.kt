package io.github.aedev.flow.player.stream

import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult

/**
 * The first attested web session one extraction opened without a playable direct URL. It costs no
 * request of its own, and it plays when every other client is blocked, as on a VPN (#2973).
 */
internal class SpareWebSession {
    private var session: VideoExtractionResult? = null

    /** Keeps [result] when a session alone can play it: broadcasts belong to the live clients. */
    fun keep(result: VideoExtractionResult) {
        if (session == null && result.isSabrSessionOnly && result.playerResponse.videoDetails?.isLive != true) session = result
    }

    fun take(): VideoExtractionResult? = session.also { session = null }
}
