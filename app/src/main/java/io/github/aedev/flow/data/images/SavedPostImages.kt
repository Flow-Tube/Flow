package io.github.aedev.flow.data.images

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.video.storage.DownloadNaming
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import io.github.aedev.flow.utils.saveToPictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SavedPostImages"
private const val FOLDER = "Flow/Posts"
private const val NAME_SEPARATOR = " - "
private const val MAX_CHANNEL_LENGTH = 40
private const val FALLBACK_MIME_TYPE = "image/jpeg"

/** One image of a community post; [number] counts from 1 within the post. */
data class PostImageSource(
    val url: String,
    val channelName: String,
    val postId: String,
    val number: Int,
)

/** An image Flow saved from a community post, as the media index lists it. */
data class SavedPostImage(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val savedAtSeconds: Long,
) {
    val id: String get() = uri.toString()
    val channelName: String get() = channelOfPostImage(name)
}

/** "Channel - postId-1", which also names the channel in the saved list and spots an image saved before. */
internal fun postImageBaseName(source: PostImageSource): String {
    val channel =
        DownloadNaming.sanitize(source.channelName, fallback = "Flow").take(MAX_CHANNEL_LENGTH).trimEnd {
            it.isHighSurrogate() ||
                it == ' '
        }
    return "$channel$NAME_SEPARATOR${source.postId}-${source.number}"
}

internal fun channelOfPostImage(fileName: String): String = fileName.substringBeforeLast(NAME_SEPARATOR)

/**
 * The images saved from community posts, in Pictures/Flow/Posts. The media index is the only list of
 * them: an app always sees the files it put there, with no permission from Android 10 on.
 */
@Singleton
class SavedPostImages
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val httpClient: OkHttpClient,
    ) {
        /** Saves each of [sources] that isn't saved yet, and returns how many are saved now. */
        suspend fun save(sources: List<PostImageSource>): Int {
            val present = list().mapTo(HashSet()) { it.name.substringBeforeLast('.') }
            return sources.count { postImageBaseName(it) in present || download(it) }
        }

        private suspend fun download(source: PostImageSource): Boolean =
            withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder().url(ThumbnailUrlResolver.originalPostImage(source.url)).build()
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use false
                        val type = response.body.contentType()
                        val mimeType = if (type?.type == "image") "image/${type.subtype}" else FALLBACK_MIME_TYPE
                        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "jpg"
                        saveToPictures(context, FOLDER, "${postImageBaseName(source)}.$extension", mimeType) { out ->
                            response.body.byteStream().copyTo(out) > 0L
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Saving a post image failed: ${e.message}")
                    false
                }
            }

        @Suppress("DEPRECATION")
        suspend fun list(): List<SavedPostImage> =
            withContext(Dispatchers.IO) {
                val folder = "${Environment.DIRECTORY_PICTURES}/$FOLDER/"
                val (where, argument) =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        "${MediaStore.Images.Media.RELATIVE_PATH} = ?" to folder
                    } else {
                        "${MediaStore.Images.Media.DATA} LIKE ?" to "%/$folder%"
                    }
                runCatching {
                    context.contentResolver
                        .query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, COLUMNS, where, arrayOf(argument), null)
                        ?.use { cursor ->
                            buildList {
                                while (cursor.moveToNext()) {
                                    add(
                                        SavedPostImage(
                                            uri =
                                                ContentUris.withAppendedId(
                                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                                    cursor.getLong(0),
                                                ),
                                            name = cursor.getString(1).orEmpty(),
                                            sizeBytes = cursor.getLong(2),
                                            savedAtSeconds = cursor.getLong(3),
                                        ),
                                    )
                                }
                            }
                        }.orEmpty()
                }.onFailure { Log.w(TAG, "Listing saved post images failed: ${it.message}") }.getOrDefault(emptyList())
            }

        /** Deletes [images], or returns the system prompt to show when some belong to an earlier install. */
        suspend fun delete(images: List<SavedPostImage>): IntentSender? =
            withContext(Dispatchers.IO) {
                val refused =
                    images.filter { image ->
                        runCatching { context.contentResolver.delete(image.uri, null, null) }.exceptionOrNull() is SecurityException
                    }
                if (refused.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext null
                runCatching { MediaStore.createDeleteRequest(context.contentResolver, refused.map { it.uri }).intentSender }.getOrNull()
            }

        private companion object {
            val COLUMNS =
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.DATE_ADDED,
                )
        }
    }
