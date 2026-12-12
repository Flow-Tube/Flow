package io.github.aedev.flow.player.buffer

import androidx.media3.common.util.UnstableApi
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** For the legacy video player singleton, which Hilt does not construct. */
@EntryPoint
@InstallIn(SingletonComponent::class)
@UnstableApi
interface RamBufferEntryPoint {
    fun ramBufferManager(): RamBufferManager
}
