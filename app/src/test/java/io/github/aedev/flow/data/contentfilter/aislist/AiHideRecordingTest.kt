package io.github.aedev.flow.data.contentfilter.aislist

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicPlaylist
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

class AiHideRecordingTest {
    private val listedId = "UCbbbbbbbbbbbbbbbbbbbbbb"
    private val otherId = "UCoooooooooooooooooooooo"
    private val aiArtist = "UCaiaiaiaiaiaiaiaiaiaiai"
    private val realArtist = "UCrealrealrealrealrealre"

    private class FakeSink : AiHideSink {
        val channels = mutableListOf<Pair<String, String>>()
        val artists = mutableListOf<Pair<String, String>>()

        override fun recordChannel(
            id: String,
            name: String,
        ) {
            channels += id to name
        }

        override fun recordArtist(
            id: String,
            name: String,
        ) {
            artists += id to name
        }
    }

    private val sink = FakeSink()

    private fun matcher(
        block: Boolean = true,
        warn: Boolean = true,
        music: Boolean = true,
        exemptIds: Set<String> = emptySet(),
    ) = AiListMatcher(
        blockEnabled = block,
        warnEnabled = warn,
        block = AiListSets(handles = setOf("slopmaker"), ids = setOf(listedId)),
        warn = AiListSets(handles = setOf("maybeslop"), ids = emptySet()),
        exemptChannelIds = exemptIds,
        exemptHandles = emptySet(),
        index = null,
        musicEnabled = music,
        music = AiListSets(handles = emptySet(), ids = setOf(aiArtist)),
        sink = sink,
    )

    private fun video(
        channelId: String = otherId,
        handle: String? = null,
    ) = Video(
        id = "v",
        title = "t",
        channelName = "Slop Maker",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 0,
        viewCount = 0,
        uploadDate = "",
        channelHandle = handle,
    )

    private fun track(vararg artists: Pair<String?, String>) =
        MusicTrack(
            videoId = "v",
            title = "t",
            artist = "Uploader",
            thumbnailUrl = "",
            duration = 0,
            artists = artists.map { (id, name) -> MusicArtist(name = name, id = id) },
        )

    @Test
    fun `labels and banners never record`() {
        val matcher = matcher()

        matcher.verdict(video(channelId = listedId))
        matcher.verdict(video(handle = "@MaybeSlop"))
        matcher.verdict(listedId, null)
        matcher.verdict(track(aiArtist to "Bot"))
        matcher.musicVerdict(listOf(aiArtist))
        matcher.artistVerdict(aiArtist)
        matcher.isOnMusicList(aiArtist)

        assertThat(sink.channels).isEmpty()
        assertThat(sink.artists).isEmpty()
    }

    @Test
    fun `a hidden video records its channel and a kept one does not`() {
        val matcher = matcher()

        assertThat(matcher.blocks(video(channelId = listedId))).isTrue()
        assertThat(matcher.blocks(video(handle = "@MaybeSlop"))).isFalse()
        assertThat(matcher.blocks(video())).isFalse()

        assertThat(sink.channels).containsExactly(listedId to "Slop Maker")
    }

    @Test
    fun `an allowed channel and a blank id are never recorded`() {
        assertThat(matcher(exemptIds = setOf(listedId)).blocks(video(channelId = listedId))).isFalse()
        assertThat(matcher().blocks(video(channelId = "", handle = "@SlopMaker"))).isTrue()

        assertThat(sink.channels).isEmpty()
    }

    @Test
    fun `a Short named later records through blocksChannel`() {
        assertThat(matcher().blocksChannel(listedId, "Reel Maker")).isTrue()
        assertThat(matcher(block = false).blocksChannel(listedId, "Reel Maker")).isFalse()

        assertThat(sink.channels).containsExactly(listedId to "Reel Maker")
    }

    @Test
    fun `a hidden track records the credited artist that matched, by name`() {
        assertThat(matcher().hides(track(realArtist to "Real", aiArtist to "Bot"))).isTrue()
        assertThat(matcher().hides(track(realArtist to "Real"))).isFalse()

        assertThat(sink.artists).containsExactly(aiArtist to "Bot")
    }

    @Test
    fun `an exempt artist is skipped for the next listed credit`() {
        val matcher = matcher(exemptIds = setOf(aiArtist))

        assertThat(matcher.hides(track(aiArtist to "Bot", listedId to "Listed"))).isTrue()

        assertThat(sink.artists).containsExactly(listedId to "Listed")
    }

    @Test
    fun `albums, artist cards and search items record their author`() {
        val matcher = matcher()
        val album = MusicPlaylist(id = "p", title = "t", thumbnailUrl = "", author = "Bot Band", authorId = aiArtist)
        val artist = ArtistDetails(name = "Bot", channelId = aiArtist, thumbnailUrl = "", subscriberCount = 0)

        assertThat(matcher.hides(album)).isTrue()
        assertThat(matcher.hides(artist)).isTrue()
        assertThat(matcher.hidesMusic(listOf(realArtist, aiArtist)) { if (it == aiArtist) "Searched" else null }).isTrue()
        assertThat(matcher(music = false).hides(artist)).isFalse()

        assertThat(sink.artists).containsExactly(aiArtist to "Bot Band", aiArtist to "Bot", aiArtist to "Searched").inOrder()
    }
}
