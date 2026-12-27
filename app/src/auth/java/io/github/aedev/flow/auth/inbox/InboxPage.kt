package io.github.aedev.flow.auth.inbox

import io.github.aedev.flow.auth.playlists.walk
import io.github.aedev.flow.data.account.ACCOUNT_NOTIFICATION
import io.github.aedev.flow.data.local.entity.NotificationEntity
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import io.github.aedev.flow.utils.relativedate.RelativeUploadDateParser
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** One of the account's notifications, with the requests that mark it read or hide it on YouTube. */
internal data class InboxItem(
    val youTubeId: String,
    val videoId: String?,
    val message: String,
    val thumbnailUrl: String?,
    val sentTime: String?,
    val path: String?,
    val readRequest: String?,
    val hideRequest: String?,
)

internal data class InboxPage(
    val items: List<InboxItem>,
    val next: String?,
)

/** A `notification/get_notification_menu` answer: its first page or a later one, which wrap the rows differently. */
internal fun parseInboxPage(body: JsonElement): InboxPage {
    val items = ArrayList<InboxItem>()
    var next: String? = null
    body.walk { node ->
        (node["notificationRenderer"] as? JsonObject)?.let { row -> row.toInboxItem()?.let { items += it } }
        (node["getNotificationMenuEndpoint"] as? JsonObject)?.text("ctoken")?.let { next = it }
    }
    return InboxPage(items.distinctBy { it.youTubeId }, next)
}

internal fun parseUnseenCount(body: JsonElement): Int? = (body.findFirstRenderer("unseenCount") as? JsonPrimitive)?.intOrNull

private fun JsonObject.toInboxItem(): InboxItem? {
    val id = text("notificationId") ?: return null
    val message = this["shortMessage"]?.plainText()?.takeIf { it.isNotBlank() } ?: return null
    val target = this["navigationEndpoint"]
    var hideRequest: String? = null
    this["contextualMenu"]?.walk { node ->
        val request = node["recordNotificationInteractionsEndpoint"] as? JsonObject ?: return@walk
        if (request["actions"]?.findFirstRenderer("hideEnclosingAction") !=
            null
        ) {
            hideRequest = request.text("serializedInteractionsRequest")
        }
    }
    return InboxItem(
        youTubeId = id,
        videoId = (target?.findFirstRenderer("videoId") as? JsonPrimitive)?.contentOrNull,
        message = message,
        thumbnailUrl = this["videoThumbnail"]?.imageUrl() ?: this["thumbnail"]?.imageUrl(),
        sentTime = this["sentTimeText"]?.plainText(),
        path = (target?.findFirstRenderer("url") as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("/") },
        readRequest = (this["recordClickEndpoint"]?.findFirstRenderer("serializedInteractionsRequest") as? JsonPrimitive)?.contentOrNull,
        hideRequest = hideRequest,
    )
}

/**
 * These rows as the inbox shows them, newest first as YouTube sent them. YouTube only says "2 days ago", so rows of the
 * same age are set a moment apart to keep their order, and one whose age cannot be read takes the time of the row above.
 */
internal fun List<InboxItem>.toNotifications(
    hl: String?,
    now: Long,
    after: Long = now,
): List<NotificationEntity> {
    var last = after
    return map { item ->
        val sent = RelativeUploadDateParser.parse(item.sentTime, hl, now) ?: last
        last = minOf(sent, last - 1)
        NotificationEntity(
            id = inboxId(item.youTubeId),
            videoId = item.videoId.orEmpty(),
            title = item.message,
            channelName = "",
            thumbnailUrl = item.thumbnailUrl,
            timestamp = last,
            isRead = true,
            type = ACCOUNT_NOTIFICATION,
        )
    }
}

/** Negative, so it never meets the id of one Flow stored. */
internal fun inboxId(youTubeId: String): Int = youTubeId.hashCode() or Int.MIN_VALUE

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonElement.plainText(): String? {
    (this as? JsonObject)?.text("simpleText")?.let { return it }
    val parts = StringBuilder()
    walk { node -> node.text("text")?.let(parts::append) }
    return parts.toString().ifEmpty { null }
}

private fun JsonElement.imageUrl(): String? = (findFirstRenderer("url") as? JsonPrimitive)?.contentOrNull
