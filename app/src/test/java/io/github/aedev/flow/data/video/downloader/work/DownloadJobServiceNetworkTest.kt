package io.github.aedev.flow.data.video.downloader.work

import android.app.Application
import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The network the download job waits for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DownloadJobServiceNetworkTest {
    @Test
    fun `the job still waits for a network with internet`() {
        val request = DownloadJobService.networkRequest(wifiOnly = false)

        assertTrue(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
    }

    @Test
    fun `the job does not rule out a VPN network`() {
        assertFalse(DownloadJobService.networkRequest(wifiOnly = false).hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
        assertFalse(DownloadJobService.networkRequest(wifiOnly = true).hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
    }

    @Test
    fun `wifi only asks for an unmetered network`() {
        assertTrue(DownloadJobService.networkRequest(wifiOnly = true).hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        assertFalse(DownloadJobService.networkRequest(wifiOnly = false).hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
    }
}
