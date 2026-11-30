package io.github.aedev.flow.platform.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeviceTierTest {
    @Test
    fun `a 128 MB TV heap is small`() {
        assertThat(DeviceTier.isSmall(memoryClassMb = 128, isLowRamDevice = false)).isTrue()
    }

    @Test
    fun `the 192 MB and 256 MB heaps most devices report are not`() {
        assertThat(DeviceTier.isSmall(memoryClassMb = 192, isLowRamDevice = false)).isFalse()
        assertThat(DeviceTier.isSmall(memoryClassMb = 256, isLowRamDevice = false)).isFalse()
    }

    @Test
    fun `a device Android flags as low-RAM is small whatever its heap`() {
        assertThat(DeviceTier.isSmall(memoryClassMb = 512, isLowRamDevice = true)).isTrue()
    }

    @Test
    fun `a TV with 2 GB or less is low-end`() {
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 1_403L * MB, is32BitOnly = false)).isTrue()
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 1_900L * MB, is32BitOnly = false)).isTrue()
    }

    @Test
    fun `a 3 GB TV with a 64-bit chip is not`() {
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 2_800L * MB, is32BitOnly = false)).isFalse()
    }

    @Test
    fun `a 32-bit-only TV is low-end whatever its RAM`() {
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 4_000L * MB, is32BitOnly = true)).isTrue()
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 0L, is32BitOnly = true)).isTrue()
    }

    @Test
    fun `an unknown RAM size alone does not make a TV low-end`() {
        assertThat(DeviceTier.isLowEndTv(isTv = true, totalRamBytes = 0L, is32BitOnly = false)).isFalse()
    }

    @Test
    fun `a phone is never a low-end TV`() {
        assertThat(DeviceTier.isLowEndTv(isTv = false, totalRamBytes = 1_403L * MB, is32BitOnly = true)).isFalse()
    }

    private companion object {
        const val MB = 1024L * 1024
    }
}
