package io.github.aedev.flow.ui.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Android TV's stand-in for the apps it leaves out: it claims the document intents and only says no app can do this. */
private const val TV_FRAMEWORK_STUBS = "com.android.tv.frameworkpackagestubs"

/** Whether [handlers], the packages that answer a document intent, include a real picker rather than TV's stub. */
internal fun hasRealDocumentPicker(handlers: List<String>): Boolean = handlers.any { it != TV_FRAMEWORK_STUBS }

/**
 * Whether rows that open a picker for every one of [actions] can work here. Many TVs ship only the
 * stub, which passes the platform's own check, and a phone can have no handler at all for one of
 * the actions (a folder picker, say) while answering another, so each action is checked on its
 * own rather than assuming the file picker stands in for the rest. Launching a picker with no
 * handler throws ActivityNotFoundException.
 */
@Composable
fun rememberDocumentPickerAvailable(vararg actions: String = arrayOf(Intent.ACTION_OPEN_DOCUMENT)): Boolean {
    val context = LocalContext.current
    val wanted = actions.toList()
    return remember(wanted, context) { wanted.all { documentPickerAvailable(context, it) } }
}

private fun documentPickerAvailable(context: Context, action: String): Boolean {
    val intent = Intent(action)
    if (action == Intent.ACTION_OPEN_DOCUMENT || action == Intent.ACTION_CREATE_DOCUMENT) {
        intent.addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
    }
    val handlers =
        context.packageManager
            .queryIntentActivities(
                intent,
                PackageManager.MATCH_DEFAULT_ONLY,
            ).map { it.activityInfo.packageName }
    return hasRealDocumentPicker(handlers)
}
