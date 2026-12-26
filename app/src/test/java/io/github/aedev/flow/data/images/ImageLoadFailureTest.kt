package io.github.aedev.flow.data.images

import coil3.network.HttpException
import coil3.network.NetworkResponse
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Which failed loads wait for the network instead of moving to the next image (#2708). */
class ImageLoadFailureTest {
    @Test
    fun `no route, a timeout and Coil's offline cache-only answer wait for the network`() {
        assertThat(ImageLoadFailure.isNetwork(UnknownHostException("i.ytimg.com"))).isTrue()
        assertThat(ImageLoadFailure.isNetwork(SocketTimeoutException())).isTrue()
        assertThat(ImageLoadFailure.isNetwork(ConnectException("Network is unreachable"))).isTrue()
        assertThat(ImageLoadFailure.isNetwork(HttpException(NetworkResponse(code = 504)))).isTrue()
        assertThat(ImageLoadFailure.isNetwork(IllegalStateException("wrapped", UnknownHostException()))).isTrue()
    }

    @Test
    fun `a missing image, a missing file and a body that does not decode move on`() {
        assertThat(ImageLoadFailure.isNetwork(HttpException(NetworkResponse(code = 404)))).isFalse()
        assertThat(ImageLoadFailure.isNetwork(FileNotFoundException("content://media/1"))).isFalse()
        assertThat(ImageLoadFailure.isNetwork(IllegalStateException("Unable to decode"))).isFalse()
        assertThat(ImageLoadFailure.isNetwork(IOException("Failed to create image decoder"))).isFalse()
    }
}
