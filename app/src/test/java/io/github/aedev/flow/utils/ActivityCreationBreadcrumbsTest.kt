package io.github.aedev.flow.utils

import android.app.Activity
import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

class ActivityCreationBreadcrumbsTest {
    private val recorded = mutableListOf<Pair<String, String>>()
    private val breadcrumbs = ActivityCreationBreadcrumbs { phase, detail -> recorded += phase to detail }

    @Test
    fun `a fresh creation is recorded as not restored`() {
        breadcrumbs.onActivityCreated(mockk<Activity>(relaxed = true), null)

        assertThat(recorded.single().first).isEqualTo("activity")
        assertThat(recorded.single().second).endsWith("onCreate restored=false")
    }

    @Test
    fun `a creation from saved state is recorded as restored`() {
        breadcrumbs.onActivityCreated(mockk<Activity>(relaxed = true), mockk<Bundle>(relaxed = true))

        assertThat(recorded.single().second).endsWith("onCreate restored=true")
    }

    @Test
    fun `other lifecycle steps record nothing`() {
        val activity = mockk<Activity>(relaxed = true)

        breadcrumbs.onActivityStarted(activity)
        breadcrumbs.onActivityStopped(activity)
        breadcrumbs.onActivityDestroyed(activity)

        assertThat(recorded).isEmpty()
    }
}
