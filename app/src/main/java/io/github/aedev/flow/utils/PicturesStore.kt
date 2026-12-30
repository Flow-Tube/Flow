package io.github.aedev.flow.utils

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

private const val PNG_MIME_TYPE = "image/png"

/**
 * Saves [bitmap] as a PNG named [name] in Pictures/[folder], where galleries show it, and reports
 * whether it was written. From Android 10 MediaStore needs no permission. Below that the public
 * folder needs the storage grant downloads ask for; without it the app's media folder, which
 * galleries also list, takes the image.
 */
suspend fun savePngToPictures(
    context: Context,
    bitmap: Bitmap,
    folder: String,
    name: String,
): Boolean = saveToPictures(context, folder, name, PNG_MIME_TYPE) { bitmap.writePngTo(it) }

/** [savePngToPictures] for a file of any image type, whose bytes [write] puts out, reporting whether it could. */
suspend fun saveToPictures(
    context: Context,
    folder: String,
    name: String,
    mimeType: String,
    write: (OutputStream) -> Boolean,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveThroughMediaStore(context, folder, name, mimeType, write)
            } else {
                saveToLegacyFolder(context, folder, name, mimeType, write)
            }
        }.getOrDefault(false)
    }

private fun saveThroughMediaStore(
    context: Context,
    folder: String,
    name: String,
    mimeType: String,
    write: (OutputStream) -> Boolean,
): Boolean {
    val resolver = context.contentResolver
    val values =
        ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$folder")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return false
    val written = runCatching { resolver.openOutputStream(uri)?.use(write) == true }.getOrDefault(false)
    if (!written) {
        resolver.delete(uri, null, null)
        return false
    }
    resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    return true
}

@Suppress("DEPRECATION")
private fun saveToLegacyFolder(
    context: Context,
    folder: String,
    name: String,
    mimeType: String,
    write: (OutputStream) -> Boolean,
): Boolean {
    val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    val root =
        if (granted) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        } else {
            context.externalMediaDirs.firstOrNull() ?: return false
        }
    val dir = File(root, folder).apply { mkdirs() }
    val base = name.substringBeforeLast('.')
    val extension = name.substringAfterLast('.', "png")
    val file =
        generateSequence(1) { it + 1 }
            .map { index -> File(dir, if (index == 1) name else "$base ($index).$extension") }
            .first { !it.exists() }
    val written = runCatching { file.outputStream().use(write) }.getOrDefault(false)
    if (written) {
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
    } else {
        file.delete()
    }
    return written
}
