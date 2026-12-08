package io.github.aedev.flow.data.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.ResponseContext
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.innertube.models.response.PlayerResponse.PlayabilityStatus
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModelHarness.Companion.video
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class SubscriptionPlayerMetadataTest {
    @Before
    fun setUp() {
        mockkObject(YouTube)
    }

    @After
    fun tearDown() {
        unmockkObject(YouTube)
    }

    private fun answer(
        status: PlayabilityStatus,
        details: PlayerResponse.VideoDetails = DETAILS,
    ) {
        coEvery { YouTube.player(any(), any(), YouTubeClient.ANDROID, any(), any(), any(), any()) } returns
            Result.success(response(status, details))
    }

    @Test
    fun `the check's lookup of a stream with no start time keeps the row's date (#2677)`() {
        val seeded = video("v1").copy(timestamp = 1_000L, duration = 0)
        val found = video("v1").copy(timestamp = 0L, duration = 0, isUpcoming = true, isScheduledLive = true, uploadDate = "")

        val folded = seeded.withCheckLookup(found)

        assertThat(folded.isUpcoming).isTrue()
        assertThat(folded.isScheduledLive).isTrue()
        assertThat(folded.timestamp).isEqualTo(1_000L)
    }

    @Test
    fun `the check's lookup of a scheduled stream takes its start time`() {
        val seeded = video("v1").copy(timestamp = 1_000L)
        val found = video("v1").copy(timestamp = 9_000L, isUpcoming = true, isScheduledLive = true)

        assertThat(seeded.withCheckLookup(found).timestamp).isEqualTo(9_000L)
    }

    @Test
    fun `the check's lookup of an upload fills its length and keeps its date`() {
        val seeded = video("v1").copy(timestamp = 1_000L, duration = 0)
        val found = video("v1").copy(timestamp = 0L, duration = 70)

        val folded = seeded.withCheckLookup(found)

        assertThat(folded.duration).isEqualTo(70)
        assertThat(folded.timestamp).isEqualTo(1_000L)
        assertThat(folded.isUpcoming).isFalse()
    }

    @Test
    fun `a stream on air is live with no length`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "0", isLive = true, isLiveContent = true))

            val row = fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.enriched

            assertThat(row?.isLive).isTrue()
            assertThat(row?.duration).isEqualTo(0)
        }

    @Test
    fun `an ended stream is a video with its length, also when the row said live`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "5400", isLive = null, isLiveContent = true))

            val row = fetchSubscriptionPlayerMetadata(video("v1").copy(isLive = true), TIMEOUT_MS)?.enriched

            assertThat(row?.isLive).isFalse()
            assertThat(row?.duration).isEqualTo(5400)
            assertThat(video("v1").copy(isLive = true).withPlayerMetadata(row!!).isLive).isFalse()
        }

    @Test
    fun `an ended stream is marked as streamed and keeps the mark on the row`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "5400", isLive = false, isLiveContent = true))
            val stored = video("v1").copy(uploadDate = "2 days ago")

            val row = fetchSubscriptionPlayerMetadata(stored, TIMEOUT_MS)?.enriched

            assertThat(row?.uploadDate).isEqualTo("Streamed 2 days ago")
            assertThat(stored.copy(uploadDate = "3 days ago").withPlayerMetadata(row!!).uploadDate).isEqualTo("Streamed 3 days ago")
        }

    @Test
    fun `a plain upload is not marked`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "300", isLive = false, isLiveContent = false))

            val row = fetchSubscriptionPlayerMetadata(video("v1").copy(uploadDate = "2 days ago"), TIMEOUT_MS)?.enriched

            assertThat(row?.uploadDate).isEqualTo("2 days ago")
        }

    @Test
    fun `a stream that ended and has no length yet is marked streamed and clears the live badge`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "0", isLive = false, isLiveContent = true))

            val streamed = fetchSubscriptionPlayerMetadata(video("v1").copy(uploadDate = "1 hour ago"), TIMEOUT_MS)?.enriched
            assertThat(streamed?.uploadDate).isEqualTo("Streamed 1 hour ago")
            assertThat(streamed?.duration).isEqualTo(0)
            val cleared = fetchSubscriptionPlayerMetadata(video("v1").copy(isLive = true), TIMEOUT_MS)?.enriched
            assertThat(cleared?.isLive).isFalse()
        }

    @Test
    fun `a plain upload with no length tells nothing new`() =
        runTest {
            answer(OK, DETAILS.copy(lengthSeconds = "0", isLive = false, isLiveContent = false))

            assertThat(fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.enriched).isNull()
        }

    @Test
    fun `an offline stream is upcoming only when YouTube says it is still to start`() =
        runTest {
            val offline = PlayabilityStatus(status = "LIVE_STREAM_OFFLINE", reason = "This live event has ended.")
            answer(offline, DETAILS.copy(lengthSeconds = "3600", isLiveContent = true))
            val ended = fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.enriched
            assertThat(ended?.isUpcoming).isFalse()
            assertThat(ended?.duration).isEqualTo(3600)

            answer(offline, DETAILS.copy(lengthSeconds = "0", isLiveContent = true, isUpcoming = true))
            assertThat(fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.enriched?.isUpcoming).isTrue()
        }

    @Test
    fun `a failed lookup is not repeated with the same client`() =
        runTest {
            coEvery { YouTube.player(any(), any(), any(), any(), any(), any(), any()) } returns Result.failure(IllegalStateException())

            assertThat(fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)).isNull()
            coVerify(exactly = 1) { YouTube.player(any(), any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `a country refusal is reported and the row still gets its duration`() =
        runTest {
            answer(REGION)

            val lookup = fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)

            assertThat(lookup?.refusedToViewer).isTrue()
            assertThat(lookup?.enriched?.duration).isEqualTo(70)
            coVerify { YouTube.player("v1", any(), YouTubeClient.ANDROID, any(), any(), YouTubeLocale.EXTRACTION, any()) }
        }

    @Test
    fun `a playable video and a plain unplayable one are not refused`() =
        runTest {
            answer(PlayabilityStatus(status = "OK", reason = null))
            assertThat(fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.refusedToViewer).isFalse()

            answer(PlayabilityStatus(status = "UNPLAYABLE", reason = "Playback on other apps has been disabled by the video owner"))
            assertThat(fetchSubscriptionPlayerMetadata(video("v1"), TIMEOUT_MS)?.refusedToViewer).isFalse()
        }

    private companion object {
        const val TIMEOUT_MS = 5_000L

        val REGION =
            PlayabilityStatus(
                status = "UNPLAYABLE",
                reason = "Video unavailable",
                errorScreen =
                    PlayabilityStatus.ErrorScreen(
                        PlayabilityStatus.ErrorScreen.PlayerErrorMessageRenderer(
                            subreason =
                                PlayerResponse.Captions.Text(
                                    simpleText = "The uploader has not made this video available in your country",
                                ),
                        ),
                    ),
            )

        val OK = PlayabilityStatus(status = "OK", reason = null)

        val DETAILS =
            PlayerResponse.VideoDetails(
                videoId = "v1",
                title = "Original title",
                author = "Channel",
                channelId = "UC1",
                lengthSeconds = "70",
            )

        fun response(
            status: PlayabilityStatus,
            details: PlayerResponse.VideoDetails = DETAILS,
        ) = PlayerResponse(
            responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
            playabilityStatus = status,
            playerConfig = null,
            streamingData = null,
            videoDetails = details,
            playbackTracking = null,
        )
    }
}
