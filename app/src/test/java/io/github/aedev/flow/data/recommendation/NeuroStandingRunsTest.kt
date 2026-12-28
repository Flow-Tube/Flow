/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A phrase is words a title wrote next to each other (#907). */
class NeuroStandingRunsTest {
    private val tokenizer = NeuroTokenizer()

    private fun runs(title: String) = NeuroStandingRuns.of(title, tokenizer)

    @Test
    fun `words written next to each other stand together`() {
        val runs = runs("Home Server Rack Tour")

        assertThat(runs).containsAtLeast("home server", "server rack", "home server rack", "server rack tour")
        assertThat(runs).doesNotContain("home rack")
    }

    @Test
    fun `words the title wrote apart do not`() {
        assertThat(runs("The World's Best Sandwich")).doesNotContain("world sandwich")
        assertThat(runs("Is Zig Better Than Rust?")).doesNotContain("zig rust")
        assertThat(runs("I Rewrote My Server in Zig")).containsNoneOf("zig server", "server zig")
    }

    @Test
    fun `a sign or a small word between two words keeps them apart`() {
        assertThat(runs("Falling From a Building | VR / 4K")).containsNoneOf("vr 4k", "building vr")
        assertThat(runs("Orbit Nine & Lumen Are Out")).containsExactly("orbit nine")
        assertThat(runs("Rick and Morty Season 9 Explained")).doesNotContain("rick morti")
    }

    @Test
    fun `a number alone may sit between two words`() {
        assertThat(runs("iPhone 17 Pro Max Review")).containsAtLeast("iphon pro", "pro max", "iphon pro max")
    }

    @Test
    fun `a measure in brackets is more than a number`() {
        val runs = runs("Marathon (42.195 km) Official Route Map")

        assertThat(runs).contains("route map")
        assertThat(runs).containsNoneOf("marathon route", "marathon route map")
    }

    @Test
    fun `no run is longer than a key may be`() {
        assertThat(runs("Home Server Rack Tour").none { it.count { c -> c == ' ' } >= NeuroKeySpec.MAX_RUN_WORDS }).isTrue()
    }

    @Test
    fun `doubled spaces and titles with nothing to read are read as they are`() {
        assertThat(runs("Building  a Home Server   From an Old Laptop")).containsExactly("home server", "old laptop")
        assertThat(runs("")).isEmpty()
        assertThat(runs("!!! ???")).isEmpty()
        assertThat(runs("Kimi")).isEmpty()
    }
}
