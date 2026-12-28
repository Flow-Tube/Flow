/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video

/**
 * [ranked] with its places taken seed by seed in turn, so the list of one watched video cannot fill the
 * related lane while the others wait (#907). The seed of the best card goes first and every seed keeps its
 * own order; a card no seed in [metadata] brought takes a turn of its own.
 */
internal fun seedsInTurn(
    ranked: List<Video>,
    metadata: Map<String, GraphCandidate>,
): List<Video> {
    if (ranked.size <= 2) return ranked
    val bySeed = LinkedHashMap<String, ArrayDeque<Video>>()
    ranked.forEach { video -> bySeed.getOrPut(metadata[video.id]?.seedId ?: video.id) { ArrayDeque() } += video }
    if (bySeed.size <= 1) return ranked
    val inTurn = ArrayList<Video>(ranked.size)
    while (inTurn.size < ranked.size) bySeed.values.forEach { waiting -> waiting.removeFirstOrNull()?.let(inTurn::add) }
    return inTurn
}
