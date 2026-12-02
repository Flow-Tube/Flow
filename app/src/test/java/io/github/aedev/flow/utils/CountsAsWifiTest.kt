package io.github.aedev.flow.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CountsAsWifiTest {
    @Test
    fun `unmetered wifi or ethernet counts as wifi either way`() {
        assertThat(countsAsWifi(wifiOrEthernet = true, notMetered = true, meteredIsMobile = true)).isTrue()
        assertThat(countsAsWifi(wifiOrEthernet = true, notMetered = true, meteredIsMobile = false)).isTrue()
    }

    @Test
    fun `metered wifi counts as mobile data only while the setting is on`() {
        assertThat(countsAsWifi(wifiOrEthernet = true, notMetered = false, meteredIsMobile = true)).isFalse()
        assertThat(countsAsWifi(wifiOrEthernet = true, notMetered = false, meteredIsMobile = false)).isTrue()
    }

    @Test
    fun `mobile data never counts as wifi, metered or not`() {
        assertThat(countsAsWifi(wifiOrEthernet = false, notMetered = true, meteredIsMobile = false)).isFalse()
        assertThat(countsAsWifi(wifiOrEthernet = false, notMetered = false, meteredIsMobile = false)).isFalse()
    }
}
