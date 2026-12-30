package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ImportResult {
    data class Added(
        val count: Int,
    ) : ImportResult

    data object SignedOut : ImportResult

    data object Failed : ImportResult
}

/**
 * Copies the account's subscriptions into Flow's when the viewer asks. It only ever adds channels Flow does not follow
 * yet, and never sends anything back to the account; [SubscriptionSync] keeps them in step from then on.
 */
@Singleton
class SubscriptionImport
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val subscriptions: SubscriptionRepository,
        private val state: SubscriptionSyncState,
    ) {
        suspend fun run(): ImportResult =
            when (val read = read()) {
                is ChannelsRead.Complete -> add(read.channels).also { noteFirstRead(read.channels) }
                is ChannelsRead.Partial -> add(read.channels)
                ChannelsRead.SignedOut -> ImportResult.SignedOut
                ChannelsRead.Failed -> ImportResult.Failed
            }

        /** The sync goes on from here, so a channel dropped on YouTube right after the import is dropped in Flow too. */
        private suspend fun noteFirstRead(channels: List<Channel>) {
            val account = accounts.current?.accountKey ?: return
            if (channels.isNotEmpty()) state.startFrom(account, channels.mapTo(HashSet()) { it.id })
        }

        /** Every channel the account follows, page by page; [ChannelsRead.Complete] only when the last page was reached. */
        internal suspend fun read(): ChannelsRead {
            val channels = LinkedHashMap<String, Channel>()
            val bells = HashMap<String, AccountBell>()
            var fields = buildJsonObject { put("browseId", CHANNELS_BROWSE_ID) }
            repeat(MAX_PAGES) { index ->
                val body =
                    when (val result = accounts.call("browse", fields, CallPurpose.PERSONAL)) {
                        is SignedResult.Ok -> result.body

                        SignedResult.NotSigned, is SignedResult.Expired -> return ChannelsRead.SignedOut

                        is SignedResult.Failed -> return if (channels.isEmpty()) {
                            ChannelsRead.Failed
                        } else {
                            ChannelsRead.Partial(
                                channels.values.toList(),
                            )
                        }
                    }
                val page = subscribedChannels(body)
                page.channels.forEach { channels.putIfAbsent(it.id, it) }
                bells += page.bells
                if (page.continuation == null) return ChannelsRead.Complete(channels.values.toList(), bells, pages = index + 1)
                fields = buildJsonObject { put("continuation", page.continuation) }
            }
            return ChannelsRead.Partial(channels.values.toList())
        }

        private suspend fun add(found: Collection<Channel>): ImportResult {
            val known = subscriptions.getAllSubscriptions().first().mapTo(HashSet()) { it.channelId }
            val now = System.currentTimeMillis()
            val added =
                found
                    .filter { it.id.isNotBlank() && it.id !in known }
                    .map {
                        ChannelSubscription(
                            channelId = it.id,
                            channelName = it.name,
                            channelThumbnail = it.thumbnailUrl,
                            subscribedAt = now,
                            isMusic = it.isMusic,
                        )
                    }
            subscriptions.subscribeAll(added)
            return ImportResult.Added(added.size)
        }

        private companion object {
            const val CHANNELS_BROWSE_ID = "FEchannels"
            const val MAX_PAGES = 40
        }
    }

internal sealed interface ChannelsRead {
    class Complete(
        val channels: List<Channel>,
        val bells: Map<String, AccountBell>,
        val pages: Int,
    ) : ChannelsRead

    class Partial(
        val channels: List<Channel>,
    ) : ChannelsRead

    data object SignedOut : ChannelsRead

    data object Failed : ChannelsRead
}

internal class ChannelsPage(
    val channels: List<Channel>,
    val continuation: String?,
    val bells: Map<String, AccountBell>,
)

/** Every channel row anywhere in the subscriptions page, and the page's next token. */
internal fun subscribedChannels(response: JsonObject): ChannelsPage {
    val channels = mutableListOf<Channel>()
    val bells = HashMap<String, AccountBell>()
    var continuation: String? = null

    fun walk(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                if ("channelRenderer" in node) {
                    val artist = isArtistChannel(node["channelRenderer"])
                    (
                        node.toFeedItem(
                            FeedItemOwner(),
                        ) as? FeedItem.RelatedChannelItem
                    )?.let { row ->
                        channels += row.channel.copy(isMusic = artist)
                        accountBell(node.getValue("channelRenderer"))?.let { bells[row.channel.id] = it }
                    }
                    return
                }
                val token = ((node["continuationCommand"] as? JsonObject)?.get("token") as? JsonPrimitive)?.contentOrNull
                if (token != null) continuation = token
                node.values.forEach(::walk)
            }

            is JsonArray -> {
                node.forEach(::walk)
            }

            else -> {
                Unit
            }
        }
    }
    walk(response)
    return ChannelsPage(channels, continuation, bells)
}

/** An official artist channel: YouTube marks it with the verified-artist badge, and Flow lists its follow under music. */
internal fun isArtistChannel(renderer: JsonElement?): Boolean =
    ((renderer as? JsonObject)?.get("ownerBadges") as? JsonArray).orEmpty().any { badge ->
        val style = ((badge as? JsonObject)?.get("metadataBadgeRenderer") as? JsonObject)?.get("style") as? JsonPrimitive
        style?.contentOrNull == ARTIST_BADGE
    }

private const val ARTIST_BADGE = "BADGE_STYLE_TYPE_VERIFIED_ARTIST"
