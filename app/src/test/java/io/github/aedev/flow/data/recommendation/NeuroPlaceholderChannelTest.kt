/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * A file on the device teaches the engine nothing, and a video with no channel of its own teaches
 * its subjects and no channel: history rows of earlier builds hold both without a mark, and the
 * viewer's file names and one made-up channel had become interests and searches.
 */
class NeuroPlaceholderChannelTest {
    private fun watched(
        id: String,
        title: String,
        channelId: String,
        channel: String = channelId,
    ): suspend FlowNeuroEngine.() -> Unit =
        {
            val video = SyntheticViewer.card(id, title, channelId, channel)
            onVideoInteraction(video, InteractionType.CLICK)
            onVideoInteraction(video, InteractionType.WATCHED, 0.9f)
        }

    @Test
    fun `a device file teaches nothing, whatever opened it`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()
            val before = engine.getBrainSnapshot()

            watched("local_77", "ScreenRecorder20260924 holiday clip", "", "ScreenRecorder")(engine)
            watched("recovered_4021", "VID 20260924 holiday clip", "local", "Local File")(engine)

            assertThat(engine.getBrainSnapshot()).isEqualTo(before)
            engine.shutdown()
        }

    @Test
    fun `a video with no channel id teaches its subject and no channel`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            watched("abcdefghij1", "Trail Running Shoes Compared", "")(engine)

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics).containsKey("trail")
            assertThat(brain.topicEvidence.getValue("trail").videoIds).containsExactly("abcdefghij1")
            assertThat(brain.topicEvidence.getValue("trail").channelIds).isEmpty()
            assertThat(brain.channelScores).isEmpty()
            assertThat(brain.channelTopicProfiles).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `the channel id downloads were filed under is no channel`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            watched("abcdefghij3", "Trail Running Shoes Compared", "local", "Trailhead")(engine)
            engine.markNotInterested(SyntheticViewer.card("abcdefghij4", "Kimi Deck Review", "local", "Deck Desk"))

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics).containsKey("trail")
            assertThat(brain.channelScores).isEmpty()
            assertThat(brain.channelTopicProfiles).isEmpty()
            assertThat(brain.suppressedChannels).isEmpty()
            assertThat(brain.topicEvidence.values.flatMap { it.channelIds }).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a real channel is learned as before`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            watched("abcdefghij5", "Trail Running Shoes Compared", "UCtrailhead", "Trailhead")(engine)

            val brain = engine.getBrainSnapshot()
            assertThat(brain.channelScores.getValue("UCtrailhead")).isGreaterThan(0.5)
            assertThat(brain.channelTopicProfiles.getValue("UCtrailhead")).containsKey("trail")
            assertThat(brain.topicEvidence.getValue("trail").channelIds).containsExactly("UCtrailhead")
            engine.shutdown()
        }

    @Test
    fun `learning the interests again leaves device files out and files no made-up channel`() =
        runBlocking<Unit> {
            val history =
                List(
                    56,
                ) { SyntheticViewer.entry("v$it", SyntheticViewer.OTHERS[it % SyntheticViewer.OTHERS.size], "Workbench", 100 - it) } +
                    List(4) { SyntheticViewer.entry("n$it", SyntheticViewer.BREAD[it], "", 30 - it, channelId = "") } +
                    SyntheticViewer.entry("d0", SyntheticViewer.BREAD[4], "Bakery", 20, channelId = "local") +
                    List(
                        6,
                    ) {
                        SyntheticViewer.entry(
                            "local_$it",
                            "ScreenRecorder2026092$it holiday clip",
                            "ScreenRecorder",
                            10 - it,
                            channelId = "",
                        )
                    } +
                    List(
                        3,
                    ) { SyntheticViewer.entry("recovered_$it", "VID 2026092$it holiday clip", "Local File", 3 - it, channelId = "local") }
            val rows = NeuroTitleRebuild.rows(history)

            val engine = SyntheticViewer().rebuilt(rows)

            val brain = engine.getBrainSnapshot()
            assertThat(rows.map { it.video.id }).containsNoneOf("local_0", "recovered_0")
            assertThat(rows).hasSize(61)
            assertThat(brain.globalVector.topics).containsKey("sourdough bread")
            assertThat(
                brain.globalVector.topics.keys
                    .filter { "holiday" in it || "screenrecorder" in it || "vid" == it },
            ).isEmpty()
            assertThat(brain.channelScores.keys).containsExactly("Workbench")
            assertThat(brain.channelTopicProfiles.keys).containsExactly("Workbench")
            engine.shutdown()
        }

    @Test
    fun `a brain that holds the made-up channels loses them when it is loaded`() =
        runBlocking<Unit> {
            val seen = SyntheticViewer.seen(3)
            val held =
                SyntheticViewer.brain().copy(
                    globalVector = ContentVector(topics = mapOf("kimi deck" to 0.4)),
                    channelScores = mapOf("" to 0.69, "local" to 0.77, "UCdeckdesk" to 0.6),
                    channelTopicProfiles =
                        mapOf("" to mapOf("holiday" to 0.2), "local" to mapOf("clip" to 0.2), "UCdeckdesk" to mapOf("kimi deck" to 0.3)),
                    topicEvidence = mapOf("kimi deck" to seen.copy(channelIds = setOf("", "local", "UCdeckdesk"))),
                )

            val engine = SyntheticViewer(held).started()

            val brain = engine.getBrainSnapshot()
            assertThat(brain.channelScores.keys).containsExactly("UCdeckdesk")
            assertThat(brain.channelTopicProfiles.keys).containsExactly("UCdeckdesk")
            assertThat(brain.topicEvidence.getValue("kimi deck").channelIds).containsExactly("UCdeckdesk")
            assertThat(brain.topicEvidence.getValue("kimi deck").videoIds).isEqualTo(seen.videoIds)
            assertThat(brain.globalVector.topics).isEqualTo(held.globalVector.topics)
            engine.shutdown()
        }

    @Test
    fun `a brain with real channels only is the same brain after the check`() {
        val brain = SyntheticViewer.brain().copy(channelScores = mapOf("UCdeckdesk" to 0.6))

        assertThat(NeuroPlaceholders.withoutPlaceholderChannels(brain)).isSameInstanceAs(brain)
    }
}
