package io.github.aedev.flow.ui.screens.history

internal const val HISTORY_FILTER_ARG = "filter"

private const val UNFINISHED_FILTER = "unfinished"

/** History as a page. Plain `history` still opens it on All; Home's Continue watching opens [UNFINISHED_HISTORY_ROUTE]. */
internal const val HISTORY_ROUTE_PATTERN = "history?$HISTORY_FILTER_ARG={$HISTORY_FILTER_ARG}"

internal const val UNFINISHED_HISTORY_ROUTE = "history?$HISTORY_FILTER_ARG=$UNFINISHED_FILTER"

/** The chip History opens on for its route's [HISTORY_FILTER_ARG]. */
internal fun historyFilterFromRoute(arg: String?): HistoryContentFilter =
    if (arg == UNFINISHED_FILTER) HistoryContentFilter.Unfinished else HistoryContentFilter.All
