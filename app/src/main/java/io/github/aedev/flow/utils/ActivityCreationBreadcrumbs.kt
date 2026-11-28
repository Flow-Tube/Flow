package io.github.aedev.flow.utils

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * A crash breadcrumb for every activity creation, saying whether it was restored from saved state,
 * so an OutOfMemoryError report shows a recreation that rebuilt the screens in memory.
 */
internal class ActivityCreationBreadcrumbs(
    private val record: (phase: String, detail: String) -> Unit = FlowCrashHandler::recordPhase,
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        record("activity", "${activity.javaClass.simpleName} onCreate restored=${savedInstanceState != null}")
    }

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
