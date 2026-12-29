package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.data.model.CommentEditText
import io.github.aedev.flow.data.model.CommentMenuAction
import io.github.aedev.flow.data.model.CommentMenuConfirm
import io.github.aedev.flow.data.model.CommentMenuKind
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The heart or unheart token of a comment's toolbar, which YouTube sends only to the video's creator. */
internal fun JsonObject.heartToolbarAction(unheart: Boolean): String? =
    entries
        .firstOrNull { (key, _) ->
            val name = key.lowercase()
            name.endsWith("command") && name.contains("heart") && name.contains("unheart") == unheart
        }?.value
        ?.performCommentAction()

/** The menu YouTube attaches to a comment, keeping only entries Flow can carry out with one comment action. */
internal fun JsonElement?.commentMenuActions(): List<CommentMenuAction> {
    val items =
        this
            ?.findFirstRenderer("menuRenderer")
            .objectOrNull()
            ?.get("items")
            .arrayOrNull()
            .orEmpty()
    return items.mapNotNull { item -> item.objectOrNull()?.toCommentMenuAction() }
}

private fun JsonObject.toCommentMenuAction(): CommentMenuAction? {
    val renderer = (this["menuServiceItemRenderer"] ?: this["menuNavigationItemRenderer"]).objectOrNull() ?: return null
    val label = renderer["text"].youtubeText()?.takeIf(String::isNotBlank) ?: return null
    val kind = menuKind(renderer["icon"].objectOrNull()?.get("iconType").stringOrNull())
    val panel = renderer.panelParams()?.let(::commentPanelDialog)
    if (panel != null) return CommentMenuAction(label, kind, panel.action, panel.confirm)
    renderer.editAction(label)?.let { return it }
    val action = renderer.performCommentAction() ?: return null
    val dialog = renderer.findFirstRenderer("confirmDialogRenderer").objectOrNull()
    return CommentMenuAction(
        label = label,
        kind = kind,
        action = action,
        confirm =
            dialog?.let {
                CommentMenuConfirm(
                    title = it["title"].youtubeText(),
                    message = (it["dialogMessages"] as? JsonArray)?.firstOrNull().youtubeText(),
                    confirmLabel =
                        it["confirmButton"]
                            .objectOrNull()
                            ?.get("buttonRenderer")
                            .objectOrNull()
                            ?.get("text")
                            .youtubeText(),
                )
            },
    )
}

private fun JsonObject.editAction(label: String): CommentMenuAction? {
    val dialog = findFirstRenderer("commentDialogRenderer") ?: findFirstRenderer("commentReplyDialogRenderer") ?: return null
    val text = dialog.objectOrNull()?.get("editableText").youtubeText() ?: return null
    val comment =
        dialog
            .findFirstRenderer("updateCommentEndpoint")
            .objectOrNull()
            ?.get("updateCommentParams")
            .stringOrNull()
    val reply =
        dialog
            .findFirstRenderer("updateCommentReplyEndpoint")
            .objectOrNull()
            ?.get("updateReplyParams")
            .stringOrNull()
    val params = comment ?: reply ?: return null
    return CommentMenuAction(label, CommentMenuKind.EDIT, params, edit = CommentEditText(text, isReply = comment == null))
}

private fun JsonObject.panelParams(): String? =
    findFirstRenderer("showEngagementPanelEndpoint")
        .objectOrNull()
        ?.get("globalConfiguration")
        .objectOrNull()
        ?.get("params")
        .stringOrNull()

private fun menuKind(iconType: String?): CommentMenuKind =
    when (iconType) {
        "KEEP" -> CommentMenuKind.PIN
        "KEEP_OFF" -> CommentMenuKind.UNPIN
        "DELETE" -> CommentMenuKind.DELETE
        "REMOVE_CIRCLE", "BLOCK", "PERSON_REMOVE", "HIDE" -> CommentMenuKind.HIDE_AUTHOR
        else -> CommentMenuKind.OTHER
    }

private fun JsonElement.performCommentAction(): String? =
    findFirstRenderer("performCommentActionEndpoint")
        .objectOrNull()
        ?.get("action")
        .stringOrNull()
        ?.takeIf(String::isNotBlank)
