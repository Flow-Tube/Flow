/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video

/** The top of a page, where a video on a blocked topic from a followed channel is not placed (#907). */
internal const val FIRST_PLACES = 10

/**
 * [videos] with the [held] ones moved out of the first [places]: they follow straight after, and every
 * other card keeps its order. A page too short to fill those places without them ends with them.
 */
internal fun notInFirstPlaces(
    videos: List<Video>,
    places: Int = FIRST_PLACES,
    held: (Video) -> Boolean,
): List<Video> {
    val first = ArrayList<Video>(places)
    val waiting = ArrayList<Video>()
    var next = 0
    while (next < videos.size && first.size < places) {
        val video = videos[next++]
        if (held(video)) waiting += video else first += video
    }
    return if (waiting.isEmpty()) videos else first + waiting + videos.subList(next, videos.size)
}
