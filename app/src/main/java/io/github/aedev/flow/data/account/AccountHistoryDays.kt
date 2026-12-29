package io.github.aedev.flow.data.account

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val FullDate = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)
private val MonthAndDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

/**
 * The day one of YouTube's history section titles names: "Today", "Yesterday", a weekday for the days before that,
 * then "Dec 6" or "Dec 6, 2025". Only English titles are read; any other wording gives null.
 */
fun historyDay(
    title: String,
    today: LocalDate,
): LocalDate? {
    val text = title.trim()
    when (text.lowercase(Locale.ROOT)) {
        "today" -> return today
        "yesterday" -> return today.minusDays(1)
    }
    DayOfWeek.entries
        .firstOrNull { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH).equals(text, ignoreCase = true) }
        ?.let { weekday -> return (2L..7L).map(today::minusDays).first { it.dayOfWeek == weekday } }
    runCatching { LocalDate.parse(text, FullDate) }.getOrNull()?.let { return it }
    return runCatching { MonthDay.parse(text, MonthAndDay) }.getOrNull()?.let { monthDay ->
        monthDay.atYear(today.year).let { if (it.isAfter(today)) it.minusYears(1) else it }
    }
}
