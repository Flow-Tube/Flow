package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64

/** Sets YouTube's own "Notify me" on the premiere or stream [videoId], or takes it off; false when YouTube refused. */
internal suspend fun YouTubeAccounts.setReminder(
    videoId: String,
    wanted: Boolean,
): Boolean {
    val endpoint = if (wanted) "notification/add_upcoming_event_reminder" else "notification/remove_upcoming_event_reminder"
    return call(endpoint, buildJsonObject { put("params", reminderParams(videoId)) }, CallPurpose.PERSONAL) is SignedResult.Ok
}

/** Protobuf `{1: videoId, 6: {1: 0, 2: 0}}`, as both of the button's states send it. */
internal fun reminderParams(videoId: String): String =
    Base64.getUrlEncoder().encodeToString(
        ProtobufWriter.encode {
            writeString(1, videoId)
            writeMessage(6) {
                writeVarint(1, 0L)
                writeVarint(2, 0L)
            }
        },
    )
