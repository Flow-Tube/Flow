package io.github.aedev.flow.auth.expiry

import io.github.aedev.flow.auth.session.ExpiryReason
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExpiryDetectorTest {
    private fun body(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun onlyA401ExpiresByStatus() {
        assertEquals(ExpiryReason.UNAUTHORIZED, ExpiryDetector.fromStatus(401))
        assertNull(ExpiryDetector.fromStatus(403))
        assertNull(ExpiryDetector.fromStatus(200))
        assertTrue(ExpiryDetector.needsRevalidation(403))
        assertFalse(ExpiryDetector.needsRevalidation(429))
    }

    @Test
    fun loggedOutInTheMainAppContextExpires() {
        assertEquals(
            ExpiryReason.SIGNED_OUT_RESPONSE,
            ExpiryDetector.fromBody(body("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}""")),
        )
        assertNull(ExpiryDetector.fromBody(body("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":false}}}""")))
    }

    @Test
    fun feedbackLoggedInZeroExpires() {
        val tracking = { value: String ->
            """{"responseContext":{"serviceTrackingParams":[
                {"service":"CSI","params":[{"key":"logged_in","value":"0"}]},
                {"service":"GFEEDBACK","params":[{"key":"e","value":"1"},{"key":"logged_in","value":"$value"}]}]}}"""
        }

        assertEquals(ExpiryReason.SIGNED_OUT_RESPONSE, ExpiryDetector.fromBody(body(tracking("0"))))
        assertNull(ExpiryDetector.fromBody(body(tracking("1"))))
    }

    @Test
    fun aResponseWithoutContextSaysNothing() {
        assertNull(ExpiryDetector.fromBody(body("""{"contents":{}}""")))
        assertNull(ExpiryDetector.fromBody(body("""{"responseContext":{"serviceTrackingParams":"odd"}}""")))
    }
}
