package io.github.aedev.flow.data.local

/**
 * The apps a link was shared to, newest first. A few more are kept than the share sheet shows, so an
 * uninstalled app leaves a gap the next one fills.
 */
internal object RecentShareTargets {
    const val SHOWN = 4
    private const val KEPT = 8

    fun decode(stored: String?): List<String> = stored.orEmpty().split('\n').filter { it.isNotBlank() }

    fun encode(targets: List<String>): String = targets.joinToString("\n")

    fun after(
        current: List<String>,
        picked: String,
    ): List<String> = (listOf(picked) + (current - picked)).take(KEPT)
}
