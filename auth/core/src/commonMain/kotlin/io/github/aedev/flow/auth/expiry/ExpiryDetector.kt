package io.github.aedev.flow.auth.expiry

import io.github.aedev.flow.auth.session.ExpiryReason
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Tells from a signed response whether YouTube still treats the request as signed in. A 403 alone is not proof:
 * bot checks answer with it too, so the caller re-validates through `account/account_menu` before expiring.
 */
object ExpiryDetector {
    fun fromStatus(status: Int): ExpiryReason? = if (status == 401) ExpiryReason.UNAUTHORIZED else null

    fun needsRevalidation(status: Int): Boolean = status == 403

    fun fromBody(response: JsonObject): ExpiryReason? {
        val context = response["responseContext"] as? JsonObject ?: return null
        val mainApp = context["mainAppWebResponseContext"] as? JsonObject
        if ((mainApp?.get("loggedOut") as? JsonPrimitive)?.booleanOrNull == true) return ExpiryReason.SIGNED_OUT_RESPONSE
        val loggedIn = feedbackParam(context["serviceTrackingParams"], "logged_in")
        return if (loggedIn == "0") ExpiryReason.SIGNED_OUT_RESPONSE else null
    }

    private fun feedbackParam(
        trackingParams: JsonElement?,
        key: String,
    ): String? =
        (trackingParams as? JsonArray)
            .orEmpty()
            .filterIsInstance<JsonObject>()
            .filter { (it["service"] as? JsonPrimitive)?.contentOrNull == "GFEEDBACK" }
            .flatMap { (it["params"] as? JsonArray).orEmpty() }
            .filterIsInstance<JsonObject>()
            .firstOrNull { (it["key"] as? JsonPrimitive)?.contentOrNull == key }
            ?.let { (it["value"] as? JsonPrimitive)?.contentOrNull }
}
