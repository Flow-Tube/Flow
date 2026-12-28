package io.github.aedev.flow.data.subscriptions

import android.content.Context
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

private const val TAG = "SubsStartupRefresh"

/**
 * Reaches [SubscriptionFeedRepository] from Android boundaries Hilt cannot construct — currently the
 * root composable's startup refresh. Confined to this file so callers never become service locators
 * themselves.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SubscriptionFeedEntryPoint {
    fun subscriptionFeedRepository(): SubscriptionFeedRepository
}

/**
 * Tops up whatever has gone stale since the app was last open. Called each time it comes to the front.
 *
 * Shares the repository's plan and queue with the Subscriptions screen, so a startup refresh and the
 * screen opening moments later do not fetch the same channels twice.
 */
suspend fun refreshSubscriptionsAtStartup(context: Context) {
    val repository =
        EntryPointAccessors
            .fromApplication(context.applicationContext, SubscriptionFeedEntryPoint::class.java)
            .subscriptionFeedRepository()

    withContext(PerformanceDispatcher.networkIO) {
        try {
            repository.refresh(repository.planAllRefresh(force = false)).collect()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Startup subscription refresh failed", e)
        }
    }
}
