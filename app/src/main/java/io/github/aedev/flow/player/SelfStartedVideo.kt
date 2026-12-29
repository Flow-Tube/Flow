/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

/**
 * The video the player started with nobody asking for it: the one before it ended, with or without
 * a countdown. Every load of that video asks, so the start is not taught to the recommendation
 * engine as a choice the viewer made (#2563). A skip or a tap never marks one.
 */
internal class SelfStartedVideo {
    @Volatile private var videoId: String? = null

    fun mark(videoId: String?) {
        this.videoId = videoId
    }

    /** The player moves on to [videoId]; the countdown's "Play now" [viewerAsked] for it. */
    fun onAdvance(
        videoId: String?,
        viewerAsked: Boolean,
    ) = mark(videoId.takeUnless { viewerAsked })

    /**
     * Whether the player started [videoId] by itself. It stays so while that video is the one
     * loading, however many times it reloads; a load of another video means the marked one is gone.
     */
    fun startedByItself(videoId: String): Boolean {
        if (this.videoId == videoId) return true
        this.videoId = null
        return false
    }
}
