package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.BellTap
import io.github.aedev.flow.data.local.SubscriptionRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the bells of followed channels in step with the account's, both ways, as [planBellSync] lays out. They are read
 * with the follows themselves, so [SubscriptionSync] hands them over and no request is made for them.
 */
@Singleton
class BellSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val subscriptions: SubscriptionRepository,
        private val state: SubscriptionSyncState,
    ) {
        /** The account's bells as last read in this run of the app, by the id Flow keeps the follow under. */
        private val known = ConcurrentHashMap<String, AccountBell>()
        private val sentAt = ConcurrentHashMap<String, Long>()

        /**
         * Sends a bell the viewer turned on or off in Flow, keeping it until YouTube takes it. False when the
         * channel's bell has not been read yet, so the follows have to be read for it to go.
         */
        suspend fun onTap(tap: BellTap): Boolean {
            if (!settings.mirrorActions.first()) return true
            val account = accounts.current?.accountKey ?: return true
            state.write(account) { record ->
                (record ?: SubscriptionSyncRecord()).let { it.copy(pendingBells = it.pendingBells + (tap.channelId to tap.enabled)) }
            }
            val bell = known[tap.channelId] ?: return false
            send(account, tap.channelId, tap.enabled, bell)
            return true
        }

        internal suspend fun onRead(
            account: String,
            read: Map<String, AccountBell>,
        ) {
            if (read.isEmpty()) return
            val record = state.read(account)
            val bells = read.mapKeys { (id, _) -> record?.aliases.orEmpty()[id] ?: id }
            known.clear()
            known.putAll(bells)
            val local = subscriptions.getAllSubscriptions().first().associate { it.channelId to it.isNotificationEnabled }
            val onAccount = bells.mapValues { it.value.setting == BellSetting.ALL }
            val now = System.currentTimeMillis()
            val settling = sentAt.filterValues { now - it < SETTLE_MS }.keys
            val plan = planBellSync(onAccount, local, record, settling)
            subscriptions.setBellsFromAccount(plan.set)
            state.write(account) { latest ->
                val current = latest ?: SubscriptionSyncRecord()
                current.copy(
                    bells = onAccount + current.bells.orEmpty().filterKeys { it in settling },
                    pendingBells = current.pendingBells.filter { (id, on) -> id in local && onAccount[id] != on },
                    bellsAdopted = true,
                )
            }
            plan.send.forEach { (id, on) -> send(account, id, on, bells.getValue(id)) }
        }

        private suspend fun send(
            account: String,
            channelId: String,
            on: Boolean,
            bell: AccountBell,
        ) {
            val before = state.read(account)?.bellsBefore?.get(channelId)
            val target =
                when {
                    on -> BellSetting.ALL
                    bell.setting != BellSetting.ALL -> bell.setting
                    else -> before ?: BellSetting.NONE
                }
            if (target != bell.setting) {
                val token = bell.tokens[target] ?: return
                val result =
                    accounts.call(
                        "notification/modify_channel_preference",
                        buildJsonObject { put("params", token) },
                        CallPurpose.PERSONAL,
                    )
                if (result !is SignedResult.Ok) return
            }
            known[channelId] = AccountBell(target, bell.tokens)
            sentAt[channelId] = System.currentTimeMillis()
            state.write(account) { latest ->
                val current = latest ?: SubscriptionSyncRecord()
                current.copy(
                    bells = current.bells?.plus(channelId to on),
                    pendingBells = if (current.pendingBells[channelId] == on) current.pendingBells - channelId else current.pendingBells,
                    bellsBefore =
                        if (on && bell.setting != BellSetting.ALL) {
                            current.bellsBefore + (channelId to bell.setting)
                        } else {
                            current.bellsBefore - channelId
                        },
                )
            }
        }

        private companion object {
            /** YouTube can answer with the older setting for a while after a change. */
            const val SETTLE_MS = 5 * 60_000L
        }
    }
