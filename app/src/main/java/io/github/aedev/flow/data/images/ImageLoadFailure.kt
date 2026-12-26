package io.github.aedev.flow.data.images

import coil3.network.HttpException
import java.io.EOFException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Tells a failed image load that only lacked a network from one whose address will never load. Coil
 * answers a request it thinks is offline with the image client's cache, and that client has none, so
 * OkHttp's 504 "only-if-cached" is a network failure too (#2708). Only transport failures count:
 * Android's ImageDecoder reports an undecodable body, such as DeArrow's empty 204 for a frame it has
 * not made yet, as an IOException, and that card has to move on to its next image.
 */
internal object ImageLoadFailure {
    private const val UNSATISFIABLE_REQUEST = 504
    private const val MAX_CAUSES = 8

    fun isNetwork(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.take(MAX_CAUSES).any { cause ->
            when (cause) {
                is UnknownHostException, is SocketException, is InterruptedIOException, is SSLException, is EOFException -> true
                is HttpException -> cause.response.code == UNSATISFIABLE_REQUEST
                else -> false
            }
        }
}
