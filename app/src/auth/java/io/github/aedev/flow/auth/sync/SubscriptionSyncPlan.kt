package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.data.model.Channel
import kotlinx.serialization.Serializable

/**
 * What the last complete read of the account's subscriptions found. [seen] and the keys of [aliases] are the account's
 * channel ids; [pending], the values of [aliases] and the keys of the bell maps are the ids Flow keeps its follows under.
 */
@Serializable
internal data class SubscriptionSyncRecord(
    val seen: Set<String> = emptySet(),
    val pending: Set<String> = emptySet(),
    val scanAtMs: Long = 0L,
    val aliases: Map<String, String> = emptyMap(),
    /** Each channel's bell on the account at the last read, on only for all uploads; null before the first read of them. */
    val bells: Map<String, Boolean>? = null,
    /** Bells turned on or off in Flow that the account does not have yet. */
    val pendingBells: Map<String, Boolean> = emptyMap(),
    /** What a bell Flow turned on was set to before, to go back to when it is turned off. */
    val bellsBefore: Map<String, BellSetting> = emptyMap(),
    /** Whether the bells on each side were put together once, after which only changes move. */
    val bellsAdopted: Boolean = false,
)

internal class SubscriptionSyncPlan(
    val add: List<Channel>,
    val remove: Set<String>,
    val unsubscribeOnAccount: Set<String>,
    val pending: Set<String>,
)

/**
 * Brings Flow's follows in step with a complete read of the account's: [account] as read now, [local] Flow's follows with
 * when each was made, [unsubscribedAt] when Flow dropped a follow, [record] the last read (null the first time).
 *
 * - A channel the account follows and Flow does not is added, unless Flow dropped it since the last read: then the drop
 *   is the newer choice, and it is sent to the account instead.
 * - A channel Flow follows that the account had at the last read and has no longer is dropped once two reads in a row
 *   agree, so one short or stale answer never takes a follow away. Follows Flow made since the last read are kept.
 * - The first read only adds: what Flow followed before it is never taken away.
 */
internal fun planSubscriptionSync(
    account: List<Channel>,
    local: Map<String, Long>,
    unsubscribedAt: Map<String, Long>,
    record: SubscriptionSyncRecord?,
): SubscriptionSyncPlan {
    val aliases = record?.aliases.orEmpty()

    fun flowId(accountId: String) = aliases[accountId] ?: accountId
    val since = record?.scanAtMs
    val droppedSince =
        if (since == null) emptySet() else unsubscribedAt.filter { (id, at) -> at > since && id !in local }.keys
    val onAccount = account.mapTo(HashSet()) { flowId(it.id) }
    val add = account.filter { flowId(it.id) !in local && flowId(it.id) !in droppedSince }.distinctBy { flowId(it.id) }
    val unsubscribe = account.filter { flowId(it.id) in droppedSince }.mapTo(HashSet()) { it.id }
    val hadBefore = record?.seen.orEmpty().mapTo(HashSet(), ::flowId) + record?.pending.orEmpty()
    val absent =
        local
            .filter { (id, at) -> id in hadBefore && id !in onAccount && since != null && at <= since }
            .keys
    val remove = absent.filterTo(HashSet()) { it in record?.pending.orEmpty() }
    return SubscriptionSyncPlan(add = add, remove = remove, unsubscribeOnAccount = unsubscribe, pending = absent - remove)
}
