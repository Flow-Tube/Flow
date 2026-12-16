package io.github.aedev.flow.data.subscriptions

import androidx.paging.PagingSource
import androidx.paging.PagingState
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException

/**
 * A selected group's uploads older than the feed stores, newest first across its channels (#2748).
 * The first load reads the first page of every channel's Videos tab at once; after that, each load
 * reads one more page of the channel whose oldest read upload is newest, until a page's worth can be
 * shown in order. The rows live only in memory, never in the feed cache.
 */
internal class GroupBacklogPagingSource(
    private val start: GroupBacklog,
    private val readPage: suspend (channelId: String, continuation: String?) -> Result<ChannelUploadsPage>,
) : PagingSource<GroupBacklog, Video>() {
    override suspend fun load(params: LoadParams<GroupBacklog>): LoadResult<GroupBacklog, Video> {
        var backlog = params.key ?: start
        val unstarted = backlog.channels.filter { !it.started && !it.exhausted }
        if (unstarted.isNotEmpty()) {
            val pages =
                coroutineScope {
                    unstarted.map { channel -> async { channel.channelId to readPage(channel.channelId, null) } }.awaitAll()
                }
            if (pages.all { (_, page) -> page.isFailure }) {
                return LoadResult.Error(pages.first().second.exceptionOrNull() ?: IOException("No channel's uploads could be read"))
            }
            pages.forEach { (channelId, page) -> backlog = backlog.withPage(channelId, page.getOrNull()) }
        }

        val shown = ArrayList<Video>()
        var reads = 0
        while (true) {
            val (released, rest) = backlog.release()
            backlog = rest
            shown += released
            if (shown.size >= params.loadSize || backlog.isDone || reads >= MAX_READS_PER_LOAD) break
            val channel = backlog.nextToRead() ?: break
            val page = readPage(channel.channelId, channel.continuation).getOrElse { return LoadResult.Error(it) }
            backlog = backlog.withPage(channel.channelId, page)
            reads++
        }
        return LoadResult.Page(data = shown, prevKey = null, nextKey = backlog.takeUnless { it.isDone })
    }

    override fun getRefreshKey(state: PagingState<GroupBacklog, Video>): GroupBacklog? = null

    companion object {
        /** Tab pages read in one load past the first; an empty page lets Paging ask again while the list still wants more. */
        const val MAX_READS_PER_LOAD = 3
    }
}
