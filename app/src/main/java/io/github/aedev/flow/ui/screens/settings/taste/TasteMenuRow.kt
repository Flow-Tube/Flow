package io.github.aedev.flow.ui.screens.settings.taste

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.skipDpadFocus

/** A [TasteMeterRow] with a menu of [options]: its ⋮ button on touch, the whole row on a remote. */
@Composable
internal fun TasteMenuRow(
    title: String,
    value: Float?,
    shape: Shape,
    detail: String,
    options: List<Pair<String, () -> Unit>>,
    leading: (@Composable () -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    TasteMeterRow(
        title = title,
        value = value,
        shape = shape,
        detail = detail,
        leading = leading,
        trailing = { ItemMenu(label = title, options = options, open = open, onOpenChange = { open = it }) },
        onDpadClick = { open = true },
    )
}

@Composable
private fun ItemMenu(
    label: String,
    options: List<Pair<String, () -> Unit>>,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
) {
    Box {
        IconButton(onClick = { onOpenChange(true) }, modifier = Modifier.skipDpadFocus()) {
            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.taste_item_actions, label))
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            options.forEach { (text, action) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onOpenChange(false)
                        action()
                    },
                )
            }
        }
    }
}
