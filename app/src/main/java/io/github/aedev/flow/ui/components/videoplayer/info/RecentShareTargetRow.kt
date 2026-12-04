package io.github.aedev.flow.ui.components.videoplayer.info

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.RecentShareTargets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val TargetIconSize = 48.dp
private val TargetWidth = 76.dp
private val TargetLabelSpacing = 6.dp
private val RowPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp)

/** An app a link was shared to before, ready to draw. */
@Immutable
internal class ShareTarget(
    val component: ComponentName,
    val label: String,
    val icon: ImageBitmap,
)

/**
 * The apps this device shared a link to most recently, read once per sheet. An app that is gone is
 * dropped from the list for good.
 */
@Composable
internal fun rememberRecentShareTargets(): State<List<ShareTarget>> {
    val context = LocalContext.current
    val iconPx = with(LocalDensity.current) { TargetIconSize.roundToPx() }
    return produceState(emptyList<ShareTarget>(), context, iconPx) {
        val preferences = PlayerPreferences(context)
        val stored = preferences.recentShareTargets.first()
        if (stored.isEmpty()) return@produceState
        val (found, gone) = withContext(Dispatchers.IO) { resolveTargets(context, stored, iconPx) }
        value = found.take(RecentShareTargets.SHOWN)
        if (gone.isNotEmpty()) preferences.forgetShareTargets(gone)
    }
}

private fun resolveTargets(
    context: Context,
    stored: List<String>,
    iconPx: Int,
): Pair<List<ShareTarget>, List<String>> {
    val packageManager = context.packageManager
    val found = mutableListOf<ShareTarget>()
    val gone = mutableListOf<String>()
    for (flat in stored) {
        if (found.size == RecentShareTargets.SHOWN) break
        val component = ComponentName.unflattenFromString(flat)
        val info =
            component?.let {
                try {
                    packageManager.getActivityInfo(it, 0)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
        if (component == null || info == null) {
            gone += flat
            continue
        }
        val icon = info.loadIcon(packageManager).toBitmap(iconPx, iconPx).asImageBitmap()
        found += ShareTarget(component, info.loadLabel(packageManager).toString(), icon)
    }
    return found to gone
}

/** The recent apps as one row of icon-over-label buttons, the way the system share sheet lists them. */
@Composable
internal fun RecentShareTargetRow(
    targets: List<ShareTarget>,
    onPick: (ShareTarget) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(RowPadding),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        targets.forEach { target ->
            Surface(
                onClick = { onPick(target) },
                shape = MaterialTheme.shapes.medium,
                color = Color.Transparent,
                modifier = Modifier.width(TargetWidth),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(bitmap = target.icon, contentDescription = null, modifier = Modifier.size(TargetIconSize))
                    Spacer(Modifier.height(TargetLabelSpacing))
                    Text(
                        text = target.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
