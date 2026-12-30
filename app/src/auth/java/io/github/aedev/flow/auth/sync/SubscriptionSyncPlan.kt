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
    /** Follows made in Flow that YouTube took, by the account's channel id, until a read lists them: when it took each. */
    val sentAt: Map<String, Long> = emptyMap(),
    /** Drops made in Flow that YouTube took, by the account's channel id: when it took each. */
    val dropSentAt: Map<String, Long> = emptyMap(),
) {
    /** When the last complete read was; null before the first, though a bell or an alias may already be noted. */
    val lastScanAtMs: Long? get() = scanAtMs.takeIf { it > 0L }
}

/** YouTube can take a while to list a new follow, or to stop listing a dropped one, so one this recent is not acted on yet. */
internal const val NEW_FOLLOW_SETTLE_MS = 5 * 60_000L

/** More follows gone at once than this are left for a later read to confirm. */
internal const val CONFIRM_NOW_MAX = 10

internal class SubscriptionSyncPlan(
    val add: List<Channel>,
    val remove: Set<String>,
    val unsubscribeOnAccount: Set<String>,
    val pending: Set<String>,
    /** Whether a second read right away may settle [pending], rather than the next visit's. */
    val confirmNow: Boolean,
)

/**
 * Brings Flow's follows in step with a complete read of the account's: [account] as read now, [local] Flow's follows with
 * when each was made, [unsubscribedAt] when Flow dropped a follow, [record] the last read (null the first time).
 *
 * - A channel the account follows and Flow does not is added, unless Flow dropped it since the last read: then the drop
 *   is the newer choice, and it is sent to the account instead. A drop YouTube took is not sent again: a channel still
 *   listed [NEW_FOLLOW_SETTLE_MS] later was followed again there.
 * - A channel Flow follows that the account had at the last read and has no longer is dropped once two reads in a row
 *   agree, so one short or stale answer never takes a follow away. A follow Flow made since the last read is kept,
 *   unless YouTube took it [NEW_FOLLOW_SETTLE_MS] ago or more: then its absence means it was dropped there.
 * - The first read only adds: what Flow followed before it is never taken away, nor is anything sent to the account.
 * - An answer listing nothing, where the account followed more than [CONFIRM_NOW_MAX] channels before, takes nothing away.
 */
internal fun planSubscriptionSync(
    account: List<Channel>,
    local: Map<String, Long>,
    unsubscribedAt: Map<String, Long>,
    record: SubscriptionSyncRecord?,
    nowMs: Long,
): SubscriptionSyncPlan {
    val aliases = record?.aliases.orEmpty()

    fun flowId(accountId: String) = aliases[accountId] ?: accountId
    val since = record?.lastScanAtMs
    val sentAt = record?.sentAt.orEmpty().mapKeys { flowId(it.key) }
    val dropSentAt = record?.dropSentAt.orEmpty().mapKeys { flowId(it.key) }

    fun dropWasTaken(
        id: String,
        droppedAt: Long,
    ) = dropSentAt[id].let { it != null && it >= droppedAt }
    val droppedSince =
        if (since == null) {
            emptySet()
        } else {
            unsubscribedAt.filter { (id, at) -> at > since && id !in local && !dropWasTaken(id, at) }.keys
        }
    val settling = dropSentAt.filterValues { nowMs - it < NEW_FOLLOW_SETTLE_MS }.keys
    val onAccount = account.mapTo(HashSet()) { flowId(it.id) }
    val add =
        account
            .filter { channel -> flowId(channel.id).let { it !in local && it !in droppedSince && it !in settling } }
            .distinctBy { flowId(it.id) }
    val unsubscribe = account.filter { flowId(it.id) in droppedSince }.mapTo(HashSet()) { it.id }
    val listedBefore = record?.seen.orEmpty().mapTo(HashSet(), ::flowId) + record?.pending.orEmpty()
    val unreadable = account.isEmpty() && listedBefore.size > CONFIRM_NOW_MAX

    fun wasOnAccount(
        id: String,
        followedAt: Long,
    ): Boolean {
        val sent = sentAt[id]
        return if (sent != null) nowMs - sent >= NEW_FOLLOW_SETTLE_MS else id in listedBefore && since != null && followedAt <= since
    }
    val absent =
        local
            .filter { (id, at) -> id !in onAccount && wasOnAccount(id, at) }
            .keys
    if (unreadable) return SubscriptionSyncPlan(add, emptySet(), unsubscribe, record?.pending.orEmpty(), confirmNow = false)
    val remove = absent.filterTo(HashSet()) { it in record?.pending.orEmpty() }
    val pending = absent - remove
    val confirmNow = pending.isNotEmpty() && pending.size <= CONFIRM_NOW_MAX && account.isNotEmpty()
    return SubscriptionSyncPlan(add = add, remove = remove, unsubscribeOnAccount = unsubscribe, pending = pending, confirmNow = confirmNow)
}

/**
 * What the next read compares with: [read] as the account listed it, less what is [dropped] there now. A follow waiting to
 * be listed waits on until a read shows it, or Flow ([local]) follows it no longer. When nothing could be read of a list
 * that held channels, what was known stays.
 */
internal fun SubscriptionSyncRecord?.afterRead(
    read: Set<String>,
    dropped: Set<String>,
    plan: SubscriptionSyncPlan,
    local: Set<String>,
    nowMs: Long,
): SubscriptionSyncRecord {
    val current = this ?: SubscriptionSyncRecord()
    if (read.isEmpty() && current.seen.size > CONFIRM_NOW_MAX) return current
    return current.copy(
        seen = read - dropped,
        pending = plan.pending,
        scanAtMs = nowMs,
        sentAt = current.sentAt.filterKeys { id -> id !in read && (current.aliases[id] ?: id).let { it in local && it !in plan.remove } },
        dropSentAt = current.dropSentAt.filterValues { nowMs - it < NEW_FOLLOW_SETTLE_MS },
    )
}
