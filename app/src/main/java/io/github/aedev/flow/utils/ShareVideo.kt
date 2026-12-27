package io.github.aedev.flow.utils

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import io.github.aedev.flow.MainActivity
import io.github.aedev.flow.R

/**
 * The canonical watch link for a video, optionally seeked to [positionSeconds].
 */
fun youtubeWatchUrl(
    videoId: String,
    positionSeconds: Long? = null,
): String {
    val watchUrl = "https://www.youtube.com/watch?v=$videoId"
    return if (positionSeconds == null) watchUrl else "$watchUrl&t=${positionSeconds}s"
}

/** The link YouTube apps register for themselves. Unlike a web link, Android never hands it back to Flow (#1420). */
internal fun youtubeAppUrl(videoId: String): String = "vnd.youtube:$videoId"

/**
 * Opens the video in a YouTube app, official or not (#2922): the only one installed, or the one
 * picked in Android's own "Open with". Without one, the watch link opens in the browser.
 */
fun openInYouTube(
    context: Context,
    videoId: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(youtubeAppUrl(videoId))))
    } catch (_: ActivityNotFoundException) {
        openInBrowser(context, youtubeWatchUrl(videoId))
    }
}

/** The selector matches browsers only, so a link Flow also handles doesn't come back to it. */
private fun openInBrowser(
    context: Context,
    url: String,
) {
    val browser =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            selector = Intent(Intent.ACTION_VIEW, Uri.parse("http:")).addCategory(Intent.CATEGORY_BROWSABLE)
        }
    try {
        context.startActivity(browser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.link_cannot_open), Toast.LENGTH_SHORT).show()
    }
}

fun youtubeShortsUrl(videoId: String): String = "https://youtube.com/shorts/$videoId"

fun youtubeMusicWatchUrl(videoId: String): String = "https://music.youtube.com/watch?v=$videoId"

/**
 * The chooser intent every "share this video" affordance raises. [linkOnly] is the user's
 * "share without text" preference: on, the payload is the bare link; off, it is the link under a
 * one-line introduction naming the video. [onChosen] hears which app the user picks.
 */
fun shareVideoIntent(
    context: Context,
    videoId: String,
    title: String,
    linkOnly: Boolean,
    isShort: Boolean = false,
    startSeconds: Long? = null,
    onChosen: IntentSender? = null,
): Intent =
    chooser(
        videoSendIntent(context, videoId, title, linkOnly, isShort, startSeconds),
        context.getString(R.string.share_video),
        onChosen,
    )

/**
 * The share a chooser wraps, for sending straight to an app the user picked before. [startSeconds]
 * opens a regular video at that time; a Short has no start time. The id goes into the translated
 * templates with the time attached, so every locale's text keeps working.
 */
fun videoSendIntent(
    context: Context,
    videoId: String,
    title: String,
    linkOnly: Boolean,
    isShort: Boolean = false,
    startSeconds: Long? = null,
): Intent {
    val linkId = if (startSeconds != null && !isShort) "$videoId&t=${startSeconds}s" else videoId
    val shareText =
        when {
            linkOnly && isShort -> youtubeShortsUrl(videoId)
            linkOnly -> context.getString(R.string.share_link_only_template, linkId)
            isShort -> context.getString(R.string.check_out_short_template, title, videoId)
            else -> context.getString(R.string.check_out_video_template, title, linkId)
        }
    return textSend(shareText, title.takeUnless { linkOnly })
}

/**
 * Puts [url] on the clipboard. From Android 13 the system confirms every copy itself, so the toast
 * with [confirmation] shows only on older versions.
 */
fun copyLinkToClipboard(
    context: Context,
    url: String,
    @StringRes confirmation: Int,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.player_action_copy_link), url))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(confirmation), Toast.LENGTH_SHORT).show()
    }
}

/** The song counterpart of [shareVideoIntent], linking to YouTube Music. */
fun shareSongIntent(
    context: Context,
    videoId: String,
    title: String,
    artist: String,
    linkOnly: Boolean,
): Intent {
    val shareText =
        if (linkOnly) {
            youtubeMusicWatchUrl(videoId)
        } else {
            context.getString(R.string.share_message_template, title, artist, videoId)
        }
    return chooser(textSend(shareText, title.takeUnless { linkOnly }), context.getString(R.string.share_song))
}

/** Shares a YouTube playlist's link, with its [title] as the subject unless only the link is shared. */
fun sharePlaylist(
    context: Context,
    playlistId: String,
    title: String,
    linkOnly: Boolean,
) = shareLink(context, "https://www.youtube.com/playlist?list=$playlistId", title, linkOnly)

/**
 * Shares [url] as plain text through the system sheet. [title] goes in the subject, which some
 * apps paste above the link, so it is left out when the user shares links without text.
 */
fun shareLink(
    context: Context,
    url: String,
    title: String,
    linkOnly: Boolean = false,
) {
    context.startActivity(chooser(textSend(url, title.takeUnless { linkOnly }), context.getString(R.string.share)))
}

private fun textSend(
    text: String,
    subject: String?,
): Intent =
    Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        putExtra(Intent.EXTRA_TEXT, text)
    }

private fun chooser(
    send: Intent,
    title: String,
    onChosen: IntentSender? = null,
): Intent = if (onChosen == null) Intent.createChooser(send, title) else Intent.createChooser(send, title, onChosen)

/**
 * Shares a playlist file, which another Flow imports when it is opened. Flow itself is left out of
 * the chooser so the sheet never offers to import the file back into the playlist it came from.
 */
fun sharePlaylistFile(
    context: Context,
    file: Uri,
    title: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = PLAYLIST_FILE_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, file)
            putExtra(Intent.EXTRA_SUBJECT, title)
            clipData = ClipData.newRawUri(title, file)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    val chooser =
        Intent.createChooser(send, context.getString(R.string.share)).apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        }
    context.startActivity(chooser)
}

const val PLAYLIST_FILE_MIME_TYPE = "application/json"

fun shareVideo(
    context: Context,
    videoId: String,
    title: String,
    linkOnly: Boolean,
    isShort: Boolean = false,
) {
    context.startActivity(shareVideoIntent(context, videoId, title, linkOnly, isShort))
}
