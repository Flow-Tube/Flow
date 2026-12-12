package io.github.aedev.flow.auth.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

internal enum class AvatarSize(
    val dp: Dp,
) {
    Row(24.dp),
    Menu(32.dp),
    Card(56.dp),
}

@Composable
internal fun AccountAvatar(
    url: String?,
    size: AvatarSize,
) {
    if (url == null) {
        Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(size.dp))
        return
    }
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size.dp).clip(CircleShape),
    )
}
