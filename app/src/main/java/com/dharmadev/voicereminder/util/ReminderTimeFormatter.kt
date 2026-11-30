package com.dharmadev.voicereminder.util

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats reminder times for display. Pure (no Android types) so it is unit-testable. */
object ReminderTimeFormatter {

    fun formatTime(time: LocalTime, is24Hour: Boolean, locale: Locale): String =
        time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale))

    fun formatDate(
        date: LocalDate,
        today: LocalDate,
        locale: Locale,
        todayLabel: String,
        tomorrowLabel: String,
    ): String = when (date) {
        today -> todayLabel
        today.plusDays(1) -> tomorrowLabel
        else -> {
            val pattern = if (date.year == today.year) "EEE, d MMM" else "EEE, d MMM yyyy"
            date.format(DateTimeFormatter.ofPattern(pattern, locale))
        }
    }

    /** e.g. "Today · 8:00 PM", "Tomorrow · 09:00", "Mon, 7 Dec · 7:00 AM". */
    fun formatWhen(
        at: ZonedDateTime,
        today: LocalDate,
        is24Hour: Boolean,
        locale: Locale,
        todayLabel: String,
        tomorrowLabel: String,
    ): String {
        val day = formatDate(at.toLocalDate(), today, locale, todayLabel, tomorrowLabel)
        return "$day · ${formatTime(at.toLocalTime(), is24Hour, locale)}"
    }
}
