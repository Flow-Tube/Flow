package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.data.model.CommentMenuConfirm
import io.github.aedev.flow.player.sabr.proto.ProtobufReader
import java.net.URLDecoder
import java.util.Base64

internal class CommentPanelDialog(
    val action: String,
    val confirm: CommentMenuConfirm,
)

/**
 * The question and comment action in a "Pin" entry's panel [params]. YouTube asks before a pin through a panel whose
 * whole dialog travels in its parameters, where other menu entries carry a plain confirm dialog.
 */
internal fun commentPanelDialog(params: String): CommentPanelDialog? =
    runCatching {
        val bytes = Base64.getUrlDecoder().decode(URLDecoder.decode(params, "UTF-8").trimEnd('='))
        val dialog = ProtobufReader(bytes).readAllFields().at(PANEL, CONTENT, ELEMENT, 1, DIALOG) ?: return null
        val button = dialog.at(CONFIRM_BUTTON, BUTTON) ?: return null
        val action = button.at(BUTTON_COMMAND, COMMENT_ACTION)?.field(1)?.asString()
        if (action.isNullOrBlank()) return null
        CommentPanelDialog(action, CommentMenuConfirm(dialog.text(TITLE), dialog.text(MESSAGE), button.text(BUTTON_TEXT)))
    }.getOrNull()

private typealias Message = Map<Int, List<ProtobufReader.Field>>

private fun Message.field(number: Int): ProtobufReader.Field? = this[number]?.firstOrNull()

private fun Message.at(vararg path: Int): Message? =
    path.fold(this as Message?) { message, number -> message?.field(number)?.asMessage()?.readAllFields() }

private fun Message.text(number: Int): String? = at(number, 1)?.field(1)?.asString()

private const val PANEL = 104
private const val CONTENT = 3
private const val ELEMENT = 79289575
private const val DIALOG = 64099105
private const val TITLE = 1
private const val MESSAGE = 8
private const val CONFIRM_BUTTON = 12
private const val BUTTON = 65153809
private const val BUTTON_TEXT = 5
private const val BUTTON_COMMAND = 7
private const val COMMENT_ACTION = 65929205
