package io.github.aedev.flow.notification

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ChannelSubscription
import org.junit.Test

class SubscriptionCheckPlanTest {
    private val belled = subscription("belled", bell = true)
    private val quiet = subscription("quiet", bell = false)
    private val subscriptions = listOf(belled, quiet)

    private fun subscription(
        id: String,
        bell: Boolean,
    ) = ChannelSubscription(channelId = id, channelName = id, channelThumbnail = "", isNotificationEnabled = bell)

    private fun entry(
        channelId: String,
        belled: Boolean,
        isShort: Boolean = false,
    ) = CheckedEntry(
        channelId = channelId,
        belled = belled,
        isShort = isShort,
        video =
            SubscriptionNotifications.NewVideoEntry(
                channelName = channelId,
                videoTitle = "t",
                videoId = "v-$channelId",
                thumbnailUrl = null,
            ),
    )

    private fun plan(
        alerts: Boolean = true,
        auto: Boolean = false,
        autoChannels: Set<String> = emptySet(),
        includeShorts: Boolean = false,
        notifyShorts: Boolean = true,
        notifyScheduled: Boolean = true,
        mutedShorts: Set<String> = emptySet(),
        mutedLive: Set<String> = emptySet(),
    ) = SubscriptionCheckPlan(
        alertsWanted = alerts,
        announceReelsInFeed = true,
        notifyShorts = notifyShorts,
        notifyScheduled = notifyScheduled,
        mutedShorts = mutedShorts,
        mutedLive = mutedLive,
        autoDownloadEnabled = auto,
        autoChannels = autoChannels,
        includeShorts = includeShorts,
    )

    @Test
    fun `alerts alone poll only belled channels and download nothing`() {
        val plan = plan()
        assertThat(plan.channelsToPoll(subscriptions)).containsExactly(belled)
        assertThat(plan.alert(entry("belled", belled = true))).isTrue()
        assertThat(plan.download(entry("belled", belled = true))).isFalse()
    }

    @Test
    fun `automatic downloads alone poll only the chosen channels and post no alert`() {
        val plan = plan(alerts = false, auto = true, autoChannels = setOf("quiet"))
        assertThat(plan.channelsToPoll(subscriptions)).containsExactly(quiet)
        assertThat(plan.download(entry("quiet", belled = false))).isTrue()
        assertThat(plan.alert(entry("quiet", belled = false))).isFalse()
    }

    @Test
    fun `both together poll the union`() {
        val plan = plan(auto = true, autoChannels = setOf("quiet"))
        assertThat(plan.channelsToPoll(subscriptions)).containsExactly(belled, quiet).inOrder()
    }

    @Test
    fun `a belled channel that is not chosen alerts without downloading`() {
        val plan = plan(auto = true, autoChannels = setOf("quiet"))
        assertThat(plan.alert(entry("belled", belled = true))).isTrue()
        assertThat(plan.download(entry("belled", belled = true))).isFalse()
    }

    @Test
    fun `a chosen channel downloads nothing while the feature is off`() {
        val plan = plan(alerts = false, auto = false, autoChannels = setOf("quiet"))
        assertThat(plan.channelsToPoll(subscriptions)).isEmpty()
        assertThat(plan.download(entry("quiet", belled = false))).isFalse()
    }

    @Test
    fun `a belled channel posts nothing while alerts are off`() {
        assertThat(plan(alerts = false).alert(entry("belled", belled = true))).isFalse()
    }

    @Test
    fun `Shorts download only when included`() {
        val short = entry("quiet", belled = false, isShort = true)
        assertThat(plan(auto = true, autoChannels = setOf("quiet")).download(short)).isFalse()
        assertThat(plan(auto = true, autoChannels = setOf("quiet"), includeShorts = true).download(short)).isTrue()
    }

    @Test
    fun `Shorts alerts keep the existing Shorts rule`() {
        val short = entry("belled", belled = true, isShort = true)
        assertThat(plan(notifyShorts = false).alert(short)).isFalse()
        assertThat(plan(notifyShorts = true).alert(short)).isTrue()
    }

    @Test
    fun `only a looked up upload is downloaded`() {
        assertThat(SubscriptionCheckPlan.downloadsKind(NewVideoKind.Upload, lookedUp = true)).isTrue()
        assertThat(SubscriptionCheckPlan.downloadsKind(NewVideoKind.Upload, lookedUp = false)).isFalse()
        assertThat(SubscriptionCheckPlan.downloadsKind(NewVideoKind.Live, lookedUp = true)).isFalse()
        assertThat(SubscriptionCheckPlan.downloadsKind(NewVideoKind.Premiere(1L), lookedUp = true)).isFalse()
        assertThat(SubscriptionCheckPlan.downloadsKind(NewVideoKind.ScheduledStream(1L), lookedUp = true)).isFalse()
    }

    @Test
    fun `a channel both belled and chosen alerts and downloads the same upload`() {
        val plan = plan(auto = true, autoChannels = setOf("belled"))
        val upload = entry("belled", belled = true)
        assertThat(plan.channelsToPoll(subscriptions)).containsExactly(belled)
        assertThat(plan.alert(upload)).isTrue()
        assertThat(plan.download(upload)).isTrue()
    }

    @Test
    fun `scheduled streams and premieres are announced by default`() {
        val kinds = listOf(NewVideoKind.UpcomingStream, NewVideoKind.ScheduledStream(1L), NewVideoKind.Premiere(1L))
        val video = entry("belled", belled = true).video

        kinds.forEach { kind ->
            assertThat(plan().announces(kind)).isTrue()
            assertThat(plan().startAlert("belled", video.copy(kind = kind))).isNull()
        }
    }

    @Test
    fun `with scheduled alerts off a stream or premiere alerts at its start instead`() {
        val plan = plan(notifyScheduled = false)
        val video = entry("belled", belled = true).video

        listOf(NewVideoKind.ScheduledStream(5L), NewVideoKind.Premiere(5L)).forEach { kind ->
            assertThat(plan.announces(kind)).isFalse()
            assertThat(plan.startAlert("belled", video.copy(kind = kind)))
                .isEqualTo(
                    UpcomingReminder(
                        videoId = video.videoId,
                        releaseTimeMs = 5L,
                        title = video.videoTitle,
                        channelName = video.channelName,
                        bellChannelId = "belled",
                        isStream = kind is NewVideoKind.ScheduledStream,
                    ),
                )
        }
    }

    @Test
    fun `with scheduled alerts off uploads and running streams still alert`() {
        val plan = plan(notifyScheduled = false)

        assertThat(plan.announces(NewVideoKind.Upload)).isTrue()
        assertThat(plan.announces(NewVideoKind.Live)).isTrue()
    }

    @Test
    fun `a stream with no start time has nothing to wait for`() {
        val plan = plan(notifyScheduled = false)
        val video = entry("belled", belled = true).video.copy(kind = NewVideoKind.UpcomingStream)

        assertThat(plan.announces(video.kind)).isFalse()
        assertThat(plan.startAlert("belled", video)).isNull()
    }

    @Test
    fun `a channel can leave Shorts out of its bell`() {
        val plan = plan(mutedShorts = setOf("belled"))

        assertThat(plan.alert(entry("belled", belled = true, isShort = true))).isFalse()
        assertThat(plan.alert(entry("belled", belled = true))).isTrue()
        assertThat(plan.alert(entry("other", belled = true, isShort = true))).isTrue()
    }

    @Test
    fun `a channel can leave streams out of its bell`() {
        val plan = plan(mutedLive = setOf("belled"))

        assertThat(plan.covers(entry("belled", belled = true), isStream = true)).isFalse()
        assertThat(plan.covers(entry("belled", belled = true), isStream = false)).isTrue()
        assertThat(plan.covers(entry("other", belled = true), isStream = true)).isTrue()
    }

    @Test
    fun `leaving kinds out of the bell keeps automatic downloads`() {
        val plan = plan(auto = true, autoChannels = setOf("belled"), includeShorts = true, mutedShorts = setOf("belled"))

        assertThat(plan.download(entry("belled", belled = true, isShort = true))).isTrue()
    }

    @Test
    fun `an unanswered video waits only when the settings depend on what it is`() {
        val upload = entry("belled", belled = true)
        val short = entry("belled", belled = true, isShort = true)

        assertThat(plan().waiting(listOf(upload), emptySet(), now = 0L)).isEmpty()
        assertThat(plan(mutedLive = setOf("other")).waiting(listOf(upload), emptySet(), now = 0L)).isEmpty()
        listOf(plan(notifyScheduled = false), plan(mutedLive = setOf("belled"))).forEach { plan ->
            assertThat(plan.waiting(listOf(upload), emptySet(), now = 0L)).containsExactly(upload)
            assertThat(plan.waiting(listOf(upload), setOf(upload.video.videoId), now = 0L)).isEmpty()
            assertThat(plan.waiting(listOf(short), emptySet(), now = 0L)).isEmpty()
        }
    }

    @Test
    fun `a collaboration does not wait when one of its channels alerts for streams`() {
        val muted = entry("belled", belled = true)
        val other = entry("other", belled = true).copy(video = muted.video)

        assertThat(plan(mutedLive = setOf("belled")).waiting(listOf(muted, other), emptySet(), now = 0L)).isEmpty()
        assertThat(plan(mutedLive = setOf("belled", "other")).waiting(listOf(muted, other), emptySet(), now = 0L))
            .containsExactly(muted, other)
    }

    @Test
    fun `an alert waits a day at most`() {
        val hour = 60L * 60L * 1000L
        val kept = entry("belled", belled = true).copy(waitingSinceMs = 0L)
        val plan = plan(mutedLive = setOf("belled"))

        assertThat(plan.waiting(listOf(kept), emptySet(), now = 23 * hour)).containsExactly(kept)
        assertThat(plan.waiting(listOf(kept), emptySet(), now = 24 * hour)).isEmpty()
    }

    @Test
    fun `a waiting video comes back with its channel's bell and keeps its first time`() {
        val stored = WaitingVideo.of(entry("belled", belled = true), now = 5L)
        val back = waitingEntries(listOf(stored), listOf(belled), now = 10L).single()

        assertThat(back).isEqualTo(entry("belled", belled = true).copy(waitingSinceMs = 5L))
        assertThat(WaitingVideo.of(back, now = 10L)).isEqualTo(stored)
        assertThat(waitingEntries(listOf(stored), listOf(belled.copy(isNotificationEnabled = false)), now = 10L).single().belled).isFalse()
        assertThat(waitingEntries(listOf(stored), listOf(quiet), now = 10L)).isEmpty()
        assertThat(waitingEntries(listOf(stored), listOf(belled), now = 5L + INBOX_WINDOW_MS)).isEmpty()
    }
}
