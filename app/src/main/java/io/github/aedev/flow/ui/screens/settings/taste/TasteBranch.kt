/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import androidx.compose.runtime.Immutable

/**
 * A row of the interest list: a group on its own, or the [groups] watched under one [pick], listed
 * beneath it. Two groups under "AI" are two interests, not one written twice: the engine keeps them
 * apart because they bring different videos, and the list shows them as branches of one heading.
 */
@Immutable
internal data class TasteBranch(
    val pick: String?,
    val groups: List<TasteGroup>,
) {
    val isTree: Boolean get() = groups.size > 1

    /** The branch's weight beside the strongest group, 0..1. */
    val share: Float get() = groups.sumOf { it.share.toDouble() }.toFloat().coerceIn(0f, 1f)
    val evidence: Int get() = groups.maxOf { it.evidence }
}

/** [groups] in their order, the ones that share a pick gathered where the first of them stood. */
internal fun tasteBranches(groups: List<TasteGroup>): List<TasteBranch> {
    val underPick = groups.groupBy { it.pick }
    val gathered = HashSet<String>()
    return groups.mapNotNull { group ->
        val pick = group.pick
        val siblings = if (pick == null) listOf(group) else underPick.getValue(pick)
        when {
            siblings.size < 2 -> TasteBranch(pick, listOf(group))
            pick != null && gathered.add(pick) -> TasteBranch(pick, siblings)
            else -> null
        }
    }
}
