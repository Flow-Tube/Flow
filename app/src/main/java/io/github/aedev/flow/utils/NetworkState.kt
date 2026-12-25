package io.github.aedev.flow.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.aedev.flow.data.local.DEFAULT_METERED_WIFI_AS_MOBILE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether these capabilities can actually reach the internet.
 *
 * Requires `NET_CAPABILITY_VALIDATED`, so an unauthenticated captive portal reads as offline.
 * Shared with [NetworkConnectivityObserver] so the polled and the observed answer cannot drift.
 */
internal fun NetworkCapabilities?.hasInternet(): Boolean =
    this != null &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

/**
 * Whether a link gets the Wi-Fi settings rather than the mobile data ones. A TV box or a docked tablet on
 * a cable is not mobile data, so Ethernet counts as Wi-Fi. A link Android reports as metered (a phone
 * hotspot, or a network the user marked metered) counts as mobile data while [meteredIsMobile] (#2152).
 */
internal fun countsAsWifi(
    wifiOrEthernet: Boolean,
    notMetered: Boolean,
    meteredIsMobile: Boolean,
): Boolean = wifiOrEthernet && (notMetered || !meteredIsMobile)

/** [countsAsWifi] for these capabilities, under the user's current metered Wi-Fi setting. */
internal fun NetworkCapabilities?.countsAsWifi(): Boolean =
    this != null &&
        countsAsWifi(
            wifiOrEthernet =
                hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            notMetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            meteredIsMobile = NetworkState.meteredWifiIsMobile.value,
        )

/**
 * Point-in-time answers to "what network am I on?".
 *
 * The same two questions had four hand-rolled answers across the player, the Shorts pager and the
 * player effects, and they disagreed on what to return when connectivity could not be read.
 * [NetworkConnectivityObserver] answers the reactive version of the same questions.
 */
object NetworkState {
    const val NO_NETWORK = "none"

    private val meteredWifiIsMobileState = MutableStateFlow(DEFAULT_METERED_WIFI_AS_MOBILE)

    /**
     * The user's "metered Wi-Fi uses mobile data quality" setting, kept current by the application so the
     * synchronous checks below and the observed ones in the UI give the same answer.
     */
    val meteredWifiIsMobile: StateFlow<Boolean> = meteredWifiIsMobileState.asStateFlow()

    fun setMeteredWifiIsMobile(enabled: Boolean) {
        meteredWifiIsMobileState.value = enabled
    }

    /**
     * Whether the active network gets the Wi-Fi settings: Wi-Fi or Ethernet, and not metered when the user
     * counts metered Wi-Fi as mobile data.
     *
     * Returns `false` when connectivity cannot be read. The player copies of this check used to
     * assume wifi in that case, which only differs when there is no active network at all — i.e.
     * when nothing is going to stream anyway — so the data-conservative answer wins.
     */
    fun isOnWifi(context: Context): Boolean = capabilities(context).countsAsWifi()

    /** Whether the active network can actually reach the internet. */
    fun isOnline(context: Context): Boolean = capabilities(context).hasInternet()

    /** Whether Android's Data Saver is holding this app's background use back on the current network. */
    fun isDataSaverOn(context: Context): Boolean =
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            manager != null && manager.isActiveNetworkMetered &&
                manager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        } catch (_: Exception) {
            false
        }

    /** Whether the active network is metered; true when it cannot be read, so data is never spent by mistake. */
    fun isMetered(context: Context): Boolean =
        try {
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: true
        } catch (_: SecurityException) {
            true
        }

    /** The active network's kind for a log line, or [NO_NETWORK]. */
    fun kind(context: Context): String {
        val capabilities = capabilities(context) ?: return NO_NETWORK
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "other"
        }
    }

    private fun capabilities(context: Context): NetworkCapabilities? =
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            manager?.getNetworkCapabilities(manager.activeNetwork)
        } catch (e: SecurityException) {
            null
        }
}
