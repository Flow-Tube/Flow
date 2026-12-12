/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.sync.mapping

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroStorage
import io.github.aedev.flow.sync.canonical.CanonicalBrain
import io.github.aedev.flow.sync.merge.BrainCrdtState
import kotlinx.serialization.json.Json
import org.junit.Test

/** "Seen enough for now" belongs to the device it was tapped on (#1388). */
class BrainMapperCooldownTest {
    private val json = Json { encodeDefaults = true }

    private val local =
        NeuroStorage.SerializableBrain(schemaVersion = 18, channelScores = mapOf("UCa" to 0.4), cooledSubjects = mapOf("regatta" to 12L))

    private fun localJson() = json.encodeToString(NeuroStorage.SerializableBrain.serializer(), local).toByteArray()

    private fun decode(bytes: ByteArray) = json.decodeFromString(NeuroStorage.SerializableBrain.serializer(), String(bytes))

    @Test
    fun `a sync merge keeps this device's cooldowns`() {
        val merged = BrainMapper.parse(localJson()).copy(channelScores = mapOf("UCa" to 0.9))

        val written = decode(BrainMapper.serializeOver(localJson(), merged))

        assertThat(written.channelScores).containsExactly("UCa", 0.9)
        assertThat(written.cooledSubjects).containsExactly("regatta", 12L)
    }

    @Test
    fun `what a peer receives carries no cooldown`() {
        val sent = BrainMapper.toCanonical(BrainMapper.parse(localJson()), "device", "1", BrainCrdtState())

        assertThat(json.encodeToString(CanonicalBrain.serializer(), sent)).doesNotContain("regatta")
    }
}
