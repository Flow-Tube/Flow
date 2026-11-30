package io.github.aedev.flow.data.contentfilter.aislist

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.model.MusicPlaylist
import io.github.aedev.flow.data.music.model.MusicTrack

enum class AiVerdict { NONE, WARN, BLOCK }

/** One list's entries as lookup sets: normalized handles without `@`, and `UC…` channel IDs. */
internal class AiListSets(
    val handles: Set<String>,
    val ids: Set<String>,
) {
    companion object {
        val EMPTY = AiListSets(emptySet(), emptySet())
    }
}

/**
 * The answer for every surface, rebuilt whenever a list, a switch, the allowlist or the
 * subscriptions change; a lookup never touches the disk or the network.
 *
 * A subscribed or allowed channel is never flagged. With hiding off, a block-list channel is still
 * labelled when labels are on: it is the more certain of the two lists.
 *
 * Video surfaces use AiSList only. Music surfaces also use the AI music artist list, which has
 * IDs only and no warn tier, so it can only hide.
 */
class AiListMatcher internal constructor(
    private val blockEnabled: Boolean,
    private val warnEnabled: Boolean,
    private val block: AiListSets,
    private val warn: AiListSets,
    private val exemptChannelIds: Set<String>,
    private val exemptHandles: Set<String>,
    private val index: ChannelHandleIndex?,
    private val musicEnabled: Boolean = false,
    private val music: AiListSets = AiListSets.EMPTY,
    private val sink: AiHideSink = AiHideSink.NONE,
) {
    val isActive: Boolean =
        (blockEnabled || warnEnabled) &&
            (block.handles.isNotEmpty() || block.ids.isNotEmpty() || warn.handles.isNotEmpty() || warn.ids.isNotEmpty())

    /** True when any music lookup can flag something: AiSList IDs or the music artist list. */
    val isMusicActive: Boolean = isActive || (musicEnabled && music.ids.isNotEmpty())

    fun verdict(video: Video): AiVerdict = verdict(video.channelId, video.channelHandle)

    /** [verdict] for a surface that leaves the video out, so the hide is counted. */
    fun blocks(video: Video): Boolean = blocksChannel(video.channelId, video.channelName, video.channelHandle)

    /** [blocks] for an item known by its channel alone, such as a Short named after the feed was built. */
    fun blocksChannel(
        channelId: String,
        channelName: String,
        handle: String? = null,
    ): Boolean {
        val blocked = verdict(channelId, handle) == AiVerdict.BLOCK
        if (blocked && channelId.isNotBlank()) sink.recordChannel(channelId, channelName)
        return blocked
    }

    fun verdict(
        channelId: String,
        handle: String?,
    ): AiVerdict {
        if (!isActive) return AiVerdict.NONE
        if (channelId.isNotBlank() && channelId in exemptChannelIds) return AiVerdict.NONE
        val id = channelId.takeIf { it.isChannelId() }
        val normalized = (handle?.takeIf(String::isNotBlank) ?: channelId.takeIf { it.startsWith('@') })?.let(AiHandle::normalize)
        if (id != null && normalized != null) index?.learn(id, normalized)
        val key = normalized ?: id?.let { index?.handleFor(it) }
        if (key != null && key in exemptHandles) return AiVerdict.NONE

        val onBlock = (key != null && key in block.handles) || (id != null && id in block.ids)
        if (onBlock && blockEnabled) return AiVerdict.BLOCK
        val onWarn = onBlock || (key != null && key in warn.handles) || (id != null && id in warn.ids)
        return if (onWarn && warnEnabled) AiVerdict.WARN else AiVerdict.NONE
    }

    /**
     * A music row: its uploader and every credited artist. One listed, non-exempt ID is enough, so
     * a collaboration with a listed artist is flagged too.
     */
    fun verdict(track: MusicTrack): AiVerdict {
        if (!isMusicActive) return AiVerdict.NONE
        return verdictOfIds(track.creditedIds()) {}
    }

    /** [verdict] for a surface that leaves the track out, so the credited artist that hid it is counted. */
    fun hides(track: MusicTrack): Boolean {
        if (!isMusicActive) return false
        return verdictOfIds(track.creditedIds()) { id ->
            sink.recordArtist(id, track.artists.firstOrNull { it.id == id }?.name ?: track.artist)
        } == AiVerdict.BLOCK
    }

    /** An album or playlist card, by its structured author. */
    fun hides(album: MusicPlaylist): Boolean =
        hidesMusic(listOfNotNull(album.authorId)) { album.authorName?.takeIf(String::isNotBlank) ?: album.author }

    fun hides(artist: ArtistDetails): Boolean = hidesMusic(listOf(artist.channelId)) { artist.name }

    /** Any music item by the IDs it credits, such as a search result's artists; [nameOf] names the one that hid it. */
    fun hidesMusic(
        ids: List<String>,
        nameOf: (String) -> String? = { null },
    ): Boolean {
        if (!isMusicActive) return false
        return verdictOfIds(ids) { id -> sink.recordArtist(id, nameOf(id).orEmpty()) } == AiVerdict.BLOCK
    }

    /** [verdict] for a music item known only by the IDs it credits, such as an album or playlist row. */
    fun musicVerdict(ids: List<String>): AiVerdict = if (isMusicActive) verdictOfIds(ids) {} else AiVerdict.NONE

    /** An artist page: which list it is on, for the banner. */
    fun artistVerdict(channelId: String): AiVerdict = musicVerdict(listOf(channelId))

    /** True when the music artist list, rather than AiSList, is why [artistVerdict] flags this artist. */
    fun isOnMusicList(channelId: String): Boolean = musicEnabled && channelId !in exemptChannelIds && channelId in music.ids

    private fun MusicTrack.creditedIds(): List<String> = artists.mapNotNull { it.id } + channelId

    /** [onBlock] gets the first credited ID that blocks, which is the artist a hide is counted against. */
    private inline fun verdictOfIds(
        ids: List<String>,
        onBlock: (String) -> Unit,
    ): AiVerdict {
        var result = AiVerdict.NONE
        for (raw in ids) {
            val id = raw.takeIf { it.isChannelId() } ?: continue
            if (id in exemptChannelIds) continue
            val listed =
                when {
                    musicEnabled && id in music.ids -> AiVerdict.BLOCK
                    isActive -> verdict(id, null)
                    else -> AiVerdict.NONE
                }
            if (listed == AiVerdict.BLOCK) {
                onBlock(id)
                return AiVerdict.BLOCK
            }
            if (listed == AiVerdict.WARN) result = AiVerdict.WARN
        }
        return result
    }

    /** Records a pair seen outside a video row, such as a channel search result or a channel page. */
    fun learn(
        channelId: String,
        handle: String?,
    ) {
        if (!isActive || !channelId.isChannelId()) return
        val normalized = handle?.let(AiHandle::normalize) ?: return
        index?.learn(channelId, normalized)
    }

    companion object {
        val NONE =
            AiListMatcher(
                blockEnabled = false,
                warnEnabled = false,
                block = AiListSets.EMPTY,
                warn = AiListSets.EMPTY,
                exemptChannelIds = emptySet(),
                exemptHandles = emptySet(),
                index = null,
            )

        private const val CHANNEL_ID_LENGTH = 24

        private fun String.isChannelId(): Boolean = length == CHANNEL_ID_LENGTH && startsWith("UC")
    }
}
