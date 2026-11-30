package io.github.aedev.flow.ui.components.videoplayer.info

/**
 * The order and visibility of the buttons under a video, as saved in settings. A button the saved
 * order has never seen joins next to the button it follows by default, not at the end, so one added
 * in an update shows up for people who reordered the row once.
 */
internal object WatchActionOrder {
    val DEFAULT: List<WatchAction> = WatchAction.entries

    private val byName = WatchAction.entries.associateBy { it.name }
    private val deviceFileActions = setOf(WatchAction.BACKGROUND, WatchAction.SHARE)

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

    /**
     * The buttons one video can use: a file on the device can only play in the background and be
     * shared, and the note button needs notes switched on.
     */
    fun forVideo(
        actions: List<WatchAction>,
        notesAvailable: Boolean,
        isDeviceFile: Boolean,
    ): List<WatchAction> =
        when {
            isDeviceFile -> actions.filter { it in deviceFileActions }
            notesAvailable -> actions
            else -> actions - WatchAction.NOTE
        }
}
