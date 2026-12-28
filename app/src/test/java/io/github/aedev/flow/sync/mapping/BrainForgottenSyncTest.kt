/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.sync.mapping

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroKeyMigration
import io.github.aedev.flow.data.recommendation.NeuroStorage
import io.github.aedev.flow.data.recommendation.NeuroTokenizer
import io.github.aedev.flow.sync.canonical.BrainLwwMaps
import io.github.aedev.flow.sync.canonical.CanonicalBrain
import io.github.aedev.flow.sync.canonical.Lww
import io.github.aedev.flow.sync.identity.Hlc
import io.github.aedev.flow.sync.merge.BrainCrdtState
import io.github.aedev.flow.sync.merge.BrainKeyRekey
import io.github.aedev.flow.sync.merge.BrainMerger
import io.github.aedev.flow.sync.protocol.SyncSerialization
import kotlinx.serialization.json.Json
import org.junit.Test

/** An interest removed on one device is removed on the devices linked to it, until one of them learns it again. */
class BrainForgottenSyncTest {
    /** One device as sync sees it: its brain and what it remembers of the last merge. */
    private class Device(
        val node: String,
        var brain: BrainMapper.SBrain = BrainMapper.SBrain(),
        var state: BrainCrdtState = BrainCrdtState(),
    ) {
        private fun own(time: Long): CanonicalBrain = BrainMapper.toCanonical(brain, node, Hlc(time, 0, node).encode(), state)

        fun sends(time: Long): CanonicalBrain = own(time).also { state = BrainCrdtState.afterExport(state, it) }

        fun receives(
            snapshot: CanonicalBrain,
            time: Long,
        ) {
            val merged = BrainMerger.merge(own(time), snapshot)
            brain = BrainMapper.writeBack(merged, brain)
            state = BrainCrdtState.afterMerge(state, merged, emptyMap())
        }

        fun removes(
            topic: String,
            time: Long,
        ) {
            brain = brain.copy(forgottenTopics = brain.forgottenTopics + (topic to time))
        }

        fun learnsAgain(topic: String) {
            brain = brain.copy(forgottenTopics = brain.forgottenTopics - topic)
        }
    }

    private fun linked(): Pair<Device, Device> {
        val phone = Device("phone")
        val tablet = Device("tablet")
        phone.removes("lantern", 1_000)
        tablet.receives(phone.sends(2_000), 2_000)
        phone.receives(tablet.sends(2_100), 2_100)
        return phone to tablet
    }

    @Test
    fun `a removal reaches the linked device`() {
        val (phone, tablet) = linked()

        assertThat(tablet.brain.forgottenTopics).containsExactly("lantern", 1_000L)
        assertThat(phone.brain.forgottenTopics).containsExactly("lantern", 1_000L)
    }

    @Test
    fun `a topic one device learns again comes back on the other`() {
        val (phone, tablet) = linked()

        tablet.learnsAgain("lantern")
        phone.receives(tablet.sends(3_000), 3_000)

        assertThat(phone.brain.forgottenTopics).isEmpty()
    }

    @Test
    fun `the device that learned it again does not take the removal back`() {
        val (phone, tablet) = linked()

        tablet.learnsAgain("lantern")
        tablet.receives(phone.sends(3_000), 3_000)

        assertThat(tablet.brain.forgottenTopics).isEmpty()
    }

    @Test
    fun `removing it once more after that holds on both`() {
        val (phone, tablet) = linked()
        tablet.learnsAgain("lantern")
        phone.receives(tablet.sends(3_000), 3_000)

        phone.removes("lantern", 4_000)
        tablet.receives(phone.sends(5_000), 5_000)

        assertThat(tablet.brain.forgottenTopics).containsExactly("lantern", 4_000L)
        assertThat(phone.brain.forgottenTopics).containsExactly("lantern", 4_000L)
    }

    @Test
    fun `sending the end of a removal again does not outrun a later removal`() {
        val (phone, tablet) = linked()
        tablet.learnsAgain("lantern")
        phone.receives(tablet.sends(3_000), 3_000)
        phone.removes("lantern", 4_000)
        val later = phone.sends(5_000)

        tablet.sends(6_000)
        tablet.receives(later, 7_000)

        assertThat(tablet.brain.forgottenTopics).containsExactly("lantern", 4_000L)
    }

    @Test
    fun `a third device hears that it was learned again`() {
        val (phone, tablet) = linked()
        val desk = Device("desk")
        desk.receives(phone.sends(2_500), 2_500)
        tablet.learnsAgain("lantern")
        phone.receives(tablet.sends(3_000), 3_000)

        desk.receives(phone.sends(4_000), 4_000)

        assertThat(desk.brain.forgottenTopics).isEmpty()
    }

    @Test
    fun `a brain without removals is sent as it was before`() {
        val plain = SyncSerialization.encodeBrain(listOf(Device("phone").sends(1_000))).lines.single()
        val removed = Device("phone").apply { removes("lantern", 500) }

        assertThat(plain).doesNotContain("forgottenTopics")
        assertThat(SyncSerialization.encodeBrain(listOf(removed.sends(1_000))).lines.single()).contains("\"forgottenTopics\":{\"lantern\"")
    }

    @Test
    fun `a peer that does not know removals leaves this device's in place`() {
        val phone = Device("phone").apply { removes("lantern", 1_000) }
        val older =
            SyncSerialization
                .decodeBrainSnapshots(
                    SyncSerialization.encodeBrain(listOf(CanonicalBrain(deviceId = "older"))).lines,
                ).single()

        phone.receives(older, 2_000)

        assertThat(phone.brain.forgottenTopics).containsExactly("lantern", 1_000L)
    }

    @Test
    fun `a removal is read by the keys of the device that receives it`() {
        val sent =
            CanonicalBrain(lwwMaps = BrainLwwMaps(forgottenTopics = mapOf("lanterns" to Lww(1_000L, Hlc(2_000, 0, "phone").encode()))))

        val read = BrainKeyRekey.canonical(sent, NeuroKeyMigration.keyFunction(NeuroTokenizer()))

        assertThat(read.lwwMaps.forgottenTopics.keys).containsExactly("lantern")
    }

    @Test
    fun `the merged removals replace the ones on disk`() {
        val json = Json { encodeDefaults = true }
        val local = NeuroStorage.SerializableBrain(schemaVersion = 21, forgottenTopics = mapOf("lantern" to 1_000L, "regatta" to 1_500L))
        val localJson = json.encodeToString(NeuroStorage.SerializableBrain.serializer(), local).toByteArray()
        val merged = BrainMapper.parse(localJson).copy(forgottenTopics = mapOf("regatta" to 1_500L))

        val written =
            json.decodeFromString(
                NeuroStorage.SerializableBrain.serializer(),
                String(BrainMapper.serializeOver(localJson, merged)),
            )

        assertThat(written.forgottenTopics).containsExactly("regatta", 1_500L)
    }
}
