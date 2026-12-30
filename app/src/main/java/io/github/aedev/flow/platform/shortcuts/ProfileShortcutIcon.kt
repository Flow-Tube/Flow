package io.github.aedev.flow.platform.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import io.github.aedev.flow.data.profile.ProfileAvatar
import io.github.aedev.flow.data.profile.ProfileAvatarPhotos
import io.github.aedev.flow.ui.components.profiles.profileInitial
import io.github.aedev.flow.ui.theme.ProfileTones
import io.github.aedev.flow.ui.theme.lightProfileTones

/**
 * A profile's avatar as an adaptive icon. A launcher draws icons outside Compose and masks them to its own shape,
 * so this repeats the avatar's fill, photo, emoji or initial on a bitmap instead of rendering the composable.
 */
internal fun profileShortcutIcon(
    context: Context,
    shortcut: ProfileShortcut,
): IconCompat {
    val profile = shortcut.profile
    val tones = lightProfileTones(profile.colorKey)
    val bitmap = createBitmap(ICON_PX, ICON_PX)
    val canvas = Canvas(bitmap)
    canvas.drawColor(tones.container.toArgb())
    val photo =
        profile.avatar
            .takeIf { it.kind == ProfileAvatar.PHOTO }
            ?.let { BitmapFactory.decodeFile(ProfileAvatarPhotos.fileFor(context, profile.id).path) }
    if (photo != null) {
        canvas.drawPhoto(photo)
    } else {
        val emoji = profile.avatar.emoji.takeIf { profile.avatar.kind == ProfileAvatar.EMOJI && it.isNotBlank() }
        canvas.drawGlyph(emoji ?: profileInitial(shortcut.label), tones)
    }
    return IconCompat.createWithAdaptiveBitmap(bitmap)
}

private fun Canvas.drawPhoto(photo: Bitmap) {
    val inset = ICON_PX * MASKED_EDGE
    drawBitmap(photo, null, RectF(inset, inset, ICON_PX - inset, ICON_PX - inset), Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun Canvas.drawGlyph(
    glyph: String,
    tones: ProfileTones,
) {
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tones.content.toArgb()
            textSize = ICON_PX * GLYPH_SIZE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    val middle = ICON_PX / 2f
    drawText(glyph, middle, middle - (paint.ascent() + paint.descent()) / 2f, paint)
}

private const val ICON_PX = 324

/** An adaptive icon is 108 dp with 18 dp on each side for the launcher's mask to cut away. */
private const val MASKED_EDGE = 18f / 108f
private const val GLYPH_SIZE = 34f / 108f
