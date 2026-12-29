package io.github.aedev.flow.ui.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.aedev.flow.R

/** Android TV's stand-in for the apps it leaves out: it claims the document intents and only says no app can do this. */
private const val TV_FRAMEWORK_STUBS = "com.android.tv.frameworkpackagestubs"

/** Whether [handlers], the packages that answer a document intent, include a real picker rather than TV's stub. */
internal fun hasRealDocumentPicker(handlers: List<String>): Boolean = handlers.any { it != TV_FRAMEWORK_STUBS }

/**
 * Whether rows that open the picker for [action] can work here. Many TVs ship only the stub, which
 * passes the platform's own check, and a phone can answer one action and not another: a Galaxy S25
 * Ultra had no folder picker (#3054).
 */
@Composable
fun rememberDocumentPickerAvailable(action: String = Intent.ACTION_OPEN_DOCUMENT): Boolean {
    val context = LocalContext.current
    return remember(action, context) { documentPickerAvailable(context, action) }
}

private fun documentPickerAvailable(
    context: Context,
    action: String,
): Boolean {
    val intent = Intent(action)
    if (action != Intent.ACTION_OPEN_DOCUMENT_TREE) intent.addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
    val handlers =
        context.packageManager
            .queryIntentActivities(
                intent,
                PackageManager.MATCH_DEFAULT_ONLY,
            ).map { it.activityInfo.packageName }
    return hasRealDocumentPicker(handlers)
}

/** Opens a file, folder or photo picker, and says so instead of crashing where no app offers one. */
class PickerLauncher<I> internal constructor(
    private val open: (I) -> Unit,
    private val onNoPicker: () -> Unit,
) {
    fun launch(input: I) {
        try {
            open(input)
        } catch (_: ActivityNotFoundException) {
            onNoPicker()
        }
    }
}

/** [rememberLauncherForActivityResult] for the picker contracts. */
@Composable
fun <I, O> rememberPickerLauncher(
    contract: ActivityResultContract<I, O>,
    onResult: (O) -> Unit,
): PickerLauncher<I> {
    val context = LocalContext.current
    val launcher: ManagedActivityResultLauncher<I, O> = rememberLauncherForActivityResult(contract, onResult)
    return remember(launcher, context) {
        PickerLauncher(
            open = { launcher.launch(it) },
            onNoPicker = { Toast.makeText(context, R.string.no_picker_app, Toast.LENGTH_LONG).show() },
        )
    }
}
