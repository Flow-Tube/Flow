package io.github.aedev.flow.ui.components.videoplayer.info

/**
 * The order and visibility of the buttons under a video, as saved in settings. A button the saved
 * order has never seen joins next to the button it follows by default, not at the end, so one added
 * in an update shows up for people who reordered the row once.
 */
internal object WatchActionOrder {
    val DEFAULT: List<WatchAction> =
        listOf(
            WatchAction.LIKE_DISLIKE,
            WatchAction.SAVE,
            WatchAction.DOWNLOAD,
            WatchAction.WATCHED,
            WatchAction.SHARE,
            WatchAction.COPY_LINK,
            WatchAction.COPY_AT_TIME,
            WatchAction.BACKGROUND,
            WatchAction.NOTE,
            WatchAction.REPORT_AI,
        )

    /** The order the row had before sharing moved up, kept for profiles that already knew it. */
    val LEGACY_DEFAULT: List<WatchAction> =
        listOf(
            WatchAction.LIKE_DISLIKE,
            WatchAction.SAVE,
            WatchAction.DOWNLOAD,
            WatchAction.WATCHED,
            WatchAction.NOTE,
            WatchAction.BACKGROUND,
            WatchAction.SHARE,
            WatchAction.COPY_LINK,
            WatchAction.COPY_AT_TIME,
            WatchAction.REPORT_AI,
        )

    private val byName = WatchAction.entries.associateBy { it.name }
    private val deviceFileActions = setOf(WatchAction.LIKE_DISLIKE, WatchAction.BACKGROUND, WatchAction.SHARE)

    /** Every button, in the saved order. */
    fun ordered(saved: String): List<WatchAction> {
        if (saved.isBlank()) return DEFAULT
        val order =
            saved
                .split(",")
                .mapNotNull { byName[it.trim()] }
                .distinct()
                .toMutableList()
        DEFAULT.forEachIndexed { index, action ->
            if (action in order) return@forEachIndexed
            val predecessor = DEFAULT.subList(0, index).lastOrNull { it in order }
            order.add(predecessor?.let { order.indexOf(it) + 1 } ?: 0, action)
        }
        return order
    }

    /** The buttons to show, in the saved order, without the hidden ones. */
    fun resolve(
        saved: String,
        hidden: Set<String>,
    ): List<WatchAction> = ordered(saved).filterNot { it.name in hidden }

    fun serialize(actions: List<WatchAction>): String = actions.distinct().joinToString(",") { it.name }

    /** The copy buttons the Share button takes over when the user wants one Share button. */
    val FOLDED_INTO_SHARE: Set<WatchAction> = setOf(WatchAction.COPY_LINK, WatchAction.COPY_AT_TIME)

    fun withShare(
        actions: List<WatchAction>,
        combineShare: Boolean,
    ): List<WatchAction> = if (combineShare) actions - FOLDED_INTO_SHARE else actions

    /**
     * [all] after the user reordered the part of it a list showed: the [shown] buttons fill the slots
     * shown buttons held, in their new order, and every button the list left out keeps its place.
     */
    fun reorderShown(
        all: List<WatchAction>,
        shown: List<WatchAction>,
    ): List<WatchAction> {
        val shownSet = shown.toSet()
        val next = shown.iterator()
        val kept = all.map { action -> if (action in shownSet && next.hasNext()) next.next() else action }
        return kept + shown.filterNot { it in all }
    }

    /** The buttons that exist at all: Report AI only while AI reporting is switched on. */
    fun available(
        actions: List<WatchAction>,
        aiReportEnabled: Boolean,
    ): List<WatchAction> = if (aiReportEnabled) actions else actions - WatchAction.REPORT_AI

    /**
     * The buttons one video can use: a file on the device can only be liked into the device's
     * favourites, play in the background and be shared, the note button needs notes switched on, Report AI needs reporting on, and a live
     * stream has no end to mark watched.
     */
    fun forVideo(
        actions: List<WatchAction>,
        notesAvailable: Boolean,
        isDeviceFile: Boolean,
        aiReportAvailable: Boolean = false,
        markWatchedAvailable: Boolean = true,
    ): List<WatchAction> {
        if (isDeviceFile) return actions.filter { it in deviceFileActions }
        val withNotes = if (notesAvailable) actions else actions - WatchAction.NOTE
        val withWatched = if (markWatchedAvailable) withNotes else withNotes - WatchAction.WATCHED
        return available(withWatched, aiReportAvailable)
    }
}
