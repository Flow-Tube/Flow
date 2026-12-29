package io.github.aedev.flow.service

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import io.github.aedev.flow.data.download.SongFileGoneException
import io.github.aedev.flow.player.stream.AccountStreams

/**
 * Whether [error] is only the account's stream of a song ending: refused, or gone with the sign-in. Another file of the
 * song is there at once, so it goes on without the wait and the warning a real failure gets.
 */
@UnstableApi
internal fun accountStreamEnded(error: PlaybackException): Boolean =
    generateSequence(error.cause) { it.cause }.any { cause ->
        when (cause) {
            is SongFileGoneException -> {
                cause.fromAccount
            }

            is HttpDataSource.InvalidResponseCodeException -> {
                cause.responseCode == 403 &&
                    AccountStreams.onRefused(cause.dataSpec.uri.toString())
            }

            else -> {
                false
            }
        }
    }
