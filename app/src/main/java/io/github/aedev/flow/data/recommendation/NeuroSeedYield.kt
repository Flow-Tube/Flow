/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.model.Video
import java.time.Instant
import java.time.ZoneId

/**
 * One seed's related list as it came: how many results it held, the ones of them Home could show at all,
 * and [ofAnyAge], those and the ones only too old for Home, which an interest chip still shows.
 */
internal data class SeedList(
    val fetched: Int,
    val showable: List<Video>,
    val ofAnyAge: List<Video> = showable,
)

/**
 * What the related lists of the seeds Home opened brought. A seed whose list held next to nothing a lane
 * could show is spent: it rests and its place goes to the next seed (#907). Only the results tell: a
 * seed's own title does not say whether its list is on the viewer's subjects.
 */
internal object NeuroSeedYield {
    /** A shorter list is a fetch cut short, not a verdict on its seed. */
    const val MIN_JUDGED = 10

    /** Out of a whole list, this many results past the relevance floor or fewer fill no lane. */
    const val SPENT_AT_MOST = 1

    /**
     * A list with nothing spends its seed at once. One result may be the floor's doing and not the seed's
     * (two fetches of one list on a watched subject gave 1 and 2), so it takes this many such lists in a row.
     */
    const val EDGE_LOOKS = 2

    /**
     * The first rest. Each time in a row a seed is found spent it rests this much longer, up to [MAX_RESTS]
     * times: a wrong verdict, or one made before the interests knew the subject, costs a week.
     */
    const val REST_MS = 7L * 24L * 60L * 60L * 1000L

    const val MAX_RESTS = 4

    /** A seed's row outlives its longest rest, so the next verdict still counts the ones before it. */
    const val LASTS_MS = 2L * MAX_RESTS * REST_MS

    /** A list is cached for 90 minutes: two readings closer together than this are one fetch, not two looks. */
    const val LOOK_APART_MS = 2L * 60L * 60L * 1000L

    const val MAX_KEPT = 300

    /** This many spent seeds of one interest, and none that ever brought anything, rest that interest's lasting seed. */
    const val GROUP_SPENT = 2

    /** Where fewer of the judged seeds than this bring anything, the floor is what fails, not the seeds. */
    const val MIN_WORKING_SHARE = 0.2

    const val DAYS_KEPT = 60

    /**
     * [earlier] after a list of [judged] results was read at [now], [passed] of them for a Home lane and
     * [ofAnyAge] for a chip; null when it is the reading [earlier] already holds.
     */
    fun next(
        earlier: NeuroContentStore.StoredSeedYield?,
        judged: Int,
        passed: Int,
        ofAnyAge: Int,
        now: Long,
    ): NeuroContentStore.StoredSeedYield? {
        val known = earlier?.takeIf { now - it.at < LASTS_MS }
        if (known != null && now - known.at < LOOK_APART_MS) return null
        val read =
            NeuroContentStore.StoredSeedYield(
                judged = judged,
                passed = passed,
                best = maxOf(passed, known?.best ?: 0),
                at = now,
                ofAnyAge = ofAnyAge,
                lows = known?.lows ?: 0,
                spells = known?.spells ?: 0,
                spentAt = known?.spentAt ?: 0L,
            )
        return when {
            judged < MIN_JUDGED -> read
            passed > SPENT_AT_MOST -> read.copy(lows = 0, spells = 0, spentAt = 0L)
            passed == 0 || read.lows + 1 >= EDGE_LOOKS -> read.copy(lows = 0, spells = read.spells + 1, spentAt = now)
            else -> read.copy(lows = read.lows + 1)
        }
    }

    fun isSpent(
        yield: NeuroContentStore.StoredSeedYield,
        now: Long,
    ): Boolean = yield.spells > 0 && yield.spentAt > 0L && now - yield.spentAt < REST_MS * minOf(yield.spells, MAX_RESTS)

    /** False while too few of the seeds judged bring anything for a spent one to mean its own list is at fault. */
    fun speaks(yields: Map<String, NeuroContentStore.StoredSeedYield>): Boolean {
        val judged = yields.values.filter { it.judged >= MIN_JUDGED }
        return judged.isNotEmpty() && judged.count { it.passed > SPENT_AT_MOST } >= judged.size * MIN_WORKING_SHARE
    }

    fun spent(
        yields: Map<String, NeuroContentStore.StoredSeedYield>,
        now: Long,
    ): Set<String> = if (speaks(yields)) yields.filterValues { isSpent(it, now) }.keys else emptySet()

    /** The spent seeds whose lists held nothing for a chip either, which shows uploads of any age. */
    fun spentAtAnyAge(
        yields: Map<String, NeuroContentStore.StoredSeedYield>,
        now: Long,
    ): Set<String> = spent(yields, now).filterTo(HashSet()) { yields.getValue(it).ofAnyAge <= SPENT_AT_MOST }

    /**
     * Those of the [spent] seeds whose interest another seed's last list filled: the interest works, so
     * such a seed is kept and asked after the others of its group ([groupOfSeed]).
     */
    fun backed(
        spent: Set<String>,
        groupOfSeed: Map<String, String>,
        yields: Map<String, NeuroContentStore.StoredSeedYield>,
    ): Set<String> {
        if (spent.isEmpty()) return emptySet()
        val working =
            yields
                .filterValues { it.judged >= MIN_JUDGED && it.passed > SPENT_AT_MOST }
                .keys
                .mapNotNullTo(HashSet()) { groupOfSeed[it] }
        return spent.filterTo(HashSet()) { seedId ->
            val group = groupOfSeed[seedId]
            group != null && group != NeuroSeedGroups.UNFILED && group in working
        }
    }

    /**
     * The interest groups whose seeds were asked and brought nothing: [GROUP_SPENT] of [groupOfSeed]'s seeds
     * are spent and none of the group ever brought more. [NeuroSeedGroups.UNFILED] is no interest and never rests.
     */
    fun restingGroups(
        groupOfSeed: Map<String, String>,
        yields: Map<String, NeuroContentStore.StoredSeedYield>,
        now: Long,
    ): Set<String> {
        if (!speaks(yields)) return emptySet()
        val dead = HashMap<String, Int>()
        val working = HashSet<String>()
        yields.forEach { (seedId, yield) ->
            val group = groupOfSeed[seedId] ?: return@forEach
            if (now - yield.at >= LASTS_MS) return@forEach
            if (yield.best > SPENT_AT_MOST) {
                working += group
            } else if (isSpent(yield, now)) {
                dead.merge(group, 1, Int::plus)
            }
        }
        return dead
            .filterTo(
                HashMap(),
            ) { (group, count) -> count >= GROUP_SPENT && group !in working && group != NeuroSeedGroups.UNFILED }
            .keys
    }

    /** What a seed's memory held when its list was read again: nothing to settle, one low list, a rest that is over, a rest still on. */
    enum class Look { PLAIN, SECOND, BACK, EARLY }

    fun lookOf(
        earlier: NeuroContentStore.StoredSeedYield?,
        now: Long,
    ): Look {
        val known = earlier?.takeIf { now - it.at < LASTS_MS }
        return when {
            known == null -> Look.PLAIN
            isSpent(known, now) -> Look.EARLY
            known.spells > 0 -> Look.BACK
            known.lows > 0 -> Look.SECOND
            else -> Look.PLAIN
        }
    }

    /**
     * [days] with one more whole list read at [now] that brought [passed] results. A [look] at a seed with
     * a low list or a rest behind it is counted by what it then brought: that is what says whether the
     * second look and the lengths of the rests are right.
     */
    fun counted(
        days: Map<String, NeuroContentStore.StoredSeedDay>,
        passed: Int,
        now: Long,
        look: Look = Look.PLAIN,
    ): Map<String, NeuroContentStore.StoredSeedDay> {
        val worked = if (passed > SPENT_AT_MOST) 1 else 0
        return onDay(days, now) { day ->
            day.copy(
                lists = day.lists + 1,
                passed = day.passed + passed,
                dead = day.dead + 1 - worked,
                second = day.second + if (look == Look.SECOND) 1 else 0,
                secondWorked = day.secondWorked + if (look == Look.SECOND) worked else 0,
                back = day.back + if (look == Look.BACK) 1 else 0,
                backWorked = day.backWorked + if (look == Look.BACK) worked else 0,
                early = day.early + if (look == Look.EARLY) 1 else 0,
                earlyWorked = day.earlyWorked + if (look == Look.EARLY) worked else 0,
            )
        }
    }

    /** [days] with [lists] more that came back at [now] too short to judge: a fetch that ran out of time, or a video with no list. */
    fun countedShort(
        days: Map<String, NeuroContentStore.StoredSeedDay>,
        lists: Int,
        now: Long,
    ): Map<String, NeuroContentStore.StoredSeedDay> = if (lists <= 0) days else onDay(days, now) { it.copy(short = it.short + lists) }

    private fun onDay(
        days: Map<String, NeuroContentStore.StoredSeedDay>,
        now: Long,
        count: (NeuroContentStore.StoredSeedDay) -> NeuroContentStore.StoredSeedDay,
    ): Map<String, NeuroContentStore.StoredSeedDay> {
        val day =
            Instant
                .ofEpochMilli(now)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        return (days + (day to count(days[day] ?: NeuroContentStore.StoredSeedDay())))
            .entries
            .sortedByDescending { it.key }
            .take(DAYS_KEPT)
            .associate { it.key to it.value }
    }

    /** When rows must go, a resting seed's goes last and a seed's with rests or a low list behind it next to last. */
    fun keepRank(
        yield: NeuroContentStore.StoredSeedYield,
        now: Long,
    ): Int =
        when {
            isSpent(yield, now) -> 2
            yield.spells > 0 || yield.lows > 0 -> 1
            else -> 0
        }
}
