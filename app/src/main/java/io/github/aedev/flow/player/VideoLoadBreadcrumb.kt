package io.github.aedev.flow.player

/** What a video load's crash breadcrumbs say about it, so a memory report shows how it was played (#2542). */
internal object VideoLoadBreadcrumb {
    fun start(
        videoId: String?,
        audioOnly: Boolean,
        height: Int,
        buffer: String,
    ): String = "load $videoId audioOnly=$audioOnly height=${if (height > 0) "${height}p" else "auto"} buffer $buffer"

    fun source(
        videoId: String?,
        loaded: Boolean,
        sabr: Boolean,
        local: Boolean,
        hls: Boolean,
        dash: Boolean,
        ladder: Boolean,
    ): String {
        val kind =
            when {
                !loaded -> "failed"
                local -> "local"
                sabr -> "sabr"
                hls -> "hls"
                dash -> "dash"
                ladder -> "ladder"
                else -> "progressive"
            }
        return "source $videoId $kind"
    }
}
