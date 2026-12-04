package io.github.aedev.flow.platform

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import androidx.core.content.IntentCompat
import io.github.aedev.flow.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Told by the system share sheet which app the user picked, so Flow's own share sheet can offer that
 * app first next time. The system fills the pick into the intent, which is why the callback is mutable.
 */
class ShareTargetChosenReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val chosen = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java) ?: return
        if (chosen.packageName == context.packageName) return
        val pending = goAsync()
        scope.launch {
            try {
                PlayerPreferences(context).recordShareTarget(chosen.flattenToString())
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 2589
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Moves an app picked from Flow's own sheet to the front; the sheet is gone before this finishes. */
        fun record(
            context: Context,
            component: ComponentName,
        ) {
            val app = context.applicationContext
            scope.launch { PlayerPreferences(app).recordShareTarget(component.flattenToString()) }
        }

        /** The callback to hand [Intent.createChooser], reporting the app the user picks. */
        fun callback(context: Context): IntentSender {
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent
                .getBroadcast(
                    context,
                    REQUEST_CODE,
                    Intent(context, ShareTargetChosenReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                ).intentSender
        }
    }
}
