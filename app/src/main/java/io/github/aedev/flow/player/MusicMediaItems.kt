package io.github.aedev.flow.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.musicvideo.MusicVideoItems
import io.github.aedev.flow.service.auto.AutoArtworkProvider

/**
 * The media item every music queue is built from, by the app and by playback resumption alike. A
 * streamed song is cached under its video id, so its audio is found again whichever URI asked.
 */
internal fun musicMediaItem(
    track: MusicTrack,
    uri: Uri,
    useCacheKey: Boolean = !LocalMediaIds.isLocal(track.videoId),
    fromVideoList: Boolean = false,
): MediaItem {
    val builder =
        MediaItem
            .Builder()
            .setUri(uri)
            .setMediaId(track.videoId)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album.takeIf(String::isNotBlank))
                    .setArtworkUri(AutoArtworkProvider.sessionArtworkUri(track.highResThumbnailUrl))
                    .setDurationMs(track.duration.takeIf { it > 0 }?.let { it * MILLIS_PER_SECOND })
                    .setExtras(
                        Bundle().apply {
                            if (fromVideoList) putBoolean(EXTRA_VIDEO_LIST_ITEM, true)
                            if (track.isPodcastEpisode) putString(EXTRA_EPISODE_SHOW, track.podcastId.orEmpty())
                        },
                    ).build(),
            )
    if (useCacheKey) builder.setCustomCacheKey(track.videoId)
    return builder.build()
}

private const val MILLIS_PER_SECOND = 1000L
private const val EXTRA_VIDEO_LIST_ITEM = "io.github.aedev.flow.VIDEO_LIST_ITEM"
private const val EXTRA_EPISODE_SHOW = "io.github.aedev.flow.EPISODE_SHOW"

/** The show a podcast episode belongs to, blank when it is not known, or null for anything but an episode. */
internal val MediaItem.episodeShowId: String?
    get() = mediaMetadata.extras?.getString(EXTRA_EPISODE_SHOW)

/**
 * A video picked from a video playlist or Watch later in the car (#1657). It plays as audio, but it is
 * not a song: it goes to the watch history instead of music taste and scrobbles.
 */
internal val MediaItem.isVideoListItem: Boolean
    get() = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_LIST_ITEM) == true

/** A song as the audio it streams, or its MediaStore file when it is on the device. */
internal fun musicAudioUri(videoId: String): Uri = LocalMediaIds.audioUri(videoId) ?: MusicVideoItems.streamUri(videoId, showsVideo = false)

/** The web artwork address of a session item, unwrapped from the car's `content://` form. */
internal val MediaMetadata.webArtworkUrl: String?
    get() = artworkUri?.toString()?.let(AutoArtworkProvider::webUrlOf)

/**
 * Points the queue's artwork at the form [AutoArtworkProvider.sessionArtworkUri] gives now, after a car
 * connects or leaves. Only metadata changes, so Media3 updates the items in place and the playing song
 * is not prepared again.
 */
internal fun Player.refreshSessionArtwork() {
    val items = List(mediaItemCount, ::getMediaItemAt)
    var changed = false
    val updated =
        items.map { item ->
            val web = item.mediaMetadata.webArtworkUrl ?: return@map item
            val next = AutoArtworkProvider.sessionArtworkUri(web)
            if (next == item.mediaMetadata.artworkUri) {
                item
            } else {
                changed = true
                item
                    .buildUpon()
                    .setMediaMetadata(
                        item.mediaMetadata
                            .buildUpon()
                            .setArtworkUri(next)
                            .build(),
                    ).build()
            }
        }
    if (changed) replaceMediaItems(0, items.size, updated)
}

/**
 * Gives the queued items still without a title the title, artist, art and length in [details]. Only
 * metadata changes, so Media3 updates them in place and the playing song is not prepared again.
 */
internal fun Player.nameUntitledItems(details: Map<String, MusicTrack>) {
    val items = List(mediaItemCount, ::getMediaItemAt)
    var changed = false
    val updated =
        items.map { item ->
            val track = details[item.mediaId]?.takeIf { item.mediaMetadata.title.isNullOrEmpty() } ?: return@map item
            changed = true
            item
                .buildUpon()
                .setMediaMetadata(
                    item.mediaMetadata
                        .buildUpon()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album.takeIf(String::isNotBlank))
                        .setArtworkUri(AutoArtworkProvider.sessionArtworkUri(track.highResThumbnailUrl))
                        .setDurationMs(track.duration.takeIf { it > 0 }?.let { it * MILLIS_PER_SECOND })
                        .build(),
                ).build()
        }
    if (changed) replaceMediaItems(0, items.size, updated)
}
