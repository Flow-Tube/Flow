package io.github.aedev.flow.data.subscriptions

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SubscriptionRefreshQueueTest {
    private val queue = SubscriptionRefreshQueue()
    private val fetched = mutableListOf<SubscriptionRefreshPlan>()
    private val group = SubscriptionRefreshPlan(listOf("a", "b"), isFullRefresh = false, scope = setOf("a", "b"))
    private val all = SubscriptionRefreshPlan(listOf("a", "b", "c", "d"), isFullRefresh = true)

    private fun progress(
        finished: Boolean = false,
        failed: Set<String> = emptySet(),
    ) = SubscriptionFeedRefreshProgress(
        videos = emptyList(),
        failedChannelIds = failed,
        failedChannelReasons = failed.associateWith { "offline" },
        processedChannels = 0,
        totalChannels = 0,
        finished = finished,
    )

    private fun TestScope.refresh(
        plan: SubscriptionRefreshPlan,
        gate: CompletableDeferred<Unit> = CompletableDeferred(Unit),
        failed: Set<String> = emptySet(),
        seen: MutableList<SubscriptionFeedRefreshProgress> = mutableListOf(),
    ): Job =
        launch {
            queue.run(plan, emit = { seen += it }) { left, publish ->
                fetched += left
                gate.await()
                progress(finished = true, failed = failed).also { publish(it) }
            }
        }

    @Test
    fun `a refresh of every channel fetches what a running group refresh leaves out`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            refresh(group, gate)
            runCurrent()
            refresh(all)
            runCurrent()
            assertThat(fetched).containsExactly(group)

            gate.complete(Unit)
            runCurrent()

            assertThat(fetched.map { it.channelIds }).containsExactly(listOf("a", "b"), listOf("c", "d")).inOrder()
            assertThat(fetched.last().isFullRefresh).isFalse()
            assertThat(queue.isRunning).isFalse()
        }

    @Test
    fun `a refresh another one covers fetches nothing and ends with it`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val seen = mutableListOf<SubscriptionFeedRefreshProgress>()
            refresh(all, gate)
            runCurrent()
            val follower = refresh(group, seen = seen)
            runCurrent()
            assertThat(follower.isActive).isTrue()

            gate.complete(Unit)
            runCurrent()

            assertThat(fetched).containsExactly(all)
            assertThat(seen.single().finished).isTrue()
            assertThat(follower.isCompleted).isTrue()
        }

    @Test
    fun `a cancelled refresh leaves its channels to the one waiting`() =
        runTest {
            val first = refresh(group, CompletableDeferred())
            runCurrent()
            refresh(all)
            runCurrent()

            first.cancelAndJoin()
            runCurrent()

            assertThat(fetched).containsExactly(group, all).inOrder()
        }

    @Test
    fun `two waiting refreshes never fetch a channel twice`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            refresh(group, gate)
            runCurrent()
            val network = CompletableDeferred<Unit>()
            refresh(all, network)
            refresh(all, network)
            runCurrent()

            gate.complete(Unit)
            runCurrent()
            network.complete(Unit)
            runCurrent()

            assertThat(fetched.flatMap { it.channelIds }).containsExactly("a", "b", "c", "d")
        }

    @Test
    fun `channels that failed in the followed refresh are still reported`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val seen = mutableListOf<SubscriptionFeedRefreshProgress>()
            refresh(group, gate, failed = setOf("b"))
            runCurrent()
            refresh(all, failed = setOf("d"), seen = seen)
            runCurrent()

            gate.complete(Unit)
            runCurrent()

            assertThat(seen.last().failedChannelIds).containsExactly("b", "d")
            assertThat(seen.last().failedChannelReasons.keys).containsExactly("b", "d")
            assertThat(seen.map { it.finished }).containsExactly(false, true).inOrder()
        }

    @Test
    fun `an empty plan does nothing`() =
        runTest {
            refresh(SubscriptionRefreshPlan.NOTHING_TO_DO)
            runCurrent()

            assertThat(fetched).isEmpty()
        }
}
