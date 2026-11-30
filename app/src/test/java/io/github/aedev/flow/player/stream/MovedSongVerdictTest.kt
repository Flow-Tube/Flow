package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MovedSongVerdictTest {
    private val moved =
        listOf(
            "VISIONOS: status=UNPLAYABLE, reason=This video is not available, details=yes",
            "MWEB: status=UNPLAYABLE, reason=This video is not available, details=yes",
            "WEB: status=UNPLAYABLE, reason=Video unavailable, details=yes",
            "TV_TIZEN: status=UNPLAYABLE, reason=This video is not available, details=yes",
        )

    @Test
    fun `a plain refusal that still describes the video may have moved`() {
        assertThat(PlayabilityVerdict.mayHaveMoved(moved)).isTrue()
        assertThat(PlayabilityVerdict.labelSafeRefusal(moved)).isTrue()
    }

    @Test
    fun `app clients alone may have moved but are not label safe`() {
        val appOnly =
            listOf(
                "VISIONOS: status=UNPLAYABLE, reason=This video is not available, details=yes",
                "all SABR clients demoted: MWEB, WEB",
                "TV_TIZEN: not asked (no signature timestamp)",
                "ANDROID_VR: status=UNPLAYABLE, reason=This video is not available, details=yes",
            )

        assertThat(PlayabilityVerdict.mayHaveMoved(appOnly)).isTrue()
        assertThat(PlayabilityVerdict.labelSafeRefusal(appOnly)).isFalse()
    }

    @Test
    fun `WEB_REMIX is not mistaken for the WEB client`() {
        val reasons = listOf("WEB_REMIX: status=UNPLAYABLE, reason=Video unavailable, details=yes")

        assertThat(PlayabilityVerdict.labelSafeRefusal(reasons)).isFalse()
    }

    @Test
    fun `a refusal without details is a removal, not a move`() {
        val reasons = moved.map { it.removeSuffix(", details=yes") }

        assertThat(PlayabilityVerdict.mayHaveMoved(reasons)).isFalse()
    }

    @Test
    fun `an unanswered client leaves the verdict open`() {
        assertThat(PlayabilityVerdict.mayHaveMoved(moved + "IOS: timeout or null response")).isFalse()
        assertThat(PlayabilityVerdict.mayHaveMoved(moved + "IOS: exception=IOException: reset")).isFalse()
        assertThat(PlayabilityVerdict.mayHaveMoved(moved + "WEB: BOT_WALL, reason=Sign in to confirm you're not a bot")).isFalse()
    }

    @Test
    fun `a client that answered with formats means the video plays somewhere`() {
        assertThat(PlayabilityVerdict.mayHaveMoved(moved + "MWEB: SABR resolved but no format survived decipher/n-transform")).isFalse()
    }

    @Test
    fun `viewer blocks and named removals are not moves`() {
        val refusals =
            listOf(
                "status=UNPLAYABLE, reason=The uploader has not made this video available in your country, details=yes",
                "status=UNPLAYABLE, reason=This video is only available to Music Premium members, details=yes",
                "status=LOGIN_REQUIRED, reason=Sign in to confirm your age, details=yes",
                "status=UNPLAYABLE, reason=This video contains content from UMG, who has blocked it on copyright grounds, details=yes",
                "status=UNPLAYABLE, reason=This video is private, details=yes",
            )

        refusals.forEach { refusal ->
            assertThat(PlayabilityVerdict.mayHaveMoved(listOf("VISIONOS: $refusal", "WEB: $refusal"))).isFalse()
        }
    }

    @Test
    fun `nothing asked means nothing known`() {
        assertThat(PlayabilityVerdict.mayHaveMoved(listOf("all SABR clients demoted: MWEB"))).isFalse()
        assertThat(PlayabilityVerdict.mayHaveMoved(emptyList())).isFalse()
    }
}
