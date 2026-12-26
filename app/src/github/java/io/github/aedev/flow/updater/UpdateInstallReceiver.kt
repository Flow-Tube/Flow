package io.github.aedev.flow.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.data.update.InstallEvent
import io.github.aedev.flow.data.update.installFailure
import javax.inject.Inject

/**
 * Receives the installer session's result: shows the system confirmation, or records a cancel or
 * failure with its reason. Android may not let a background start show the confirmation, so the
 * installer keeps it for the update page to show again.
 */
@AndroidEntryPoint
class UpdateInstallReceiver : BroadcastReceiver() {
    @Inject
    lateinit var installer: AppUpdateInstaller

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                installer.onConfirmationNeeded(confirm)
                confirm?.let { runCatching { context.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                Unit
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                installer.onEvent(InstallEvent.Aborted)
            }

            else -> {
                Log.w(TAG, "Update install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                installer.onEvent(InstallEvent.Rejected(installFailure(status)))
            }
        }
    }

    private companion object {
        const val TAG = "UpdateInstallReceiver"
    }
}
