package com.dharmadev.voicereminder.util

import com.dharmadev.voicereminder.testutil.KOLKATA
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.util.Locale

class ReminderTimeFormatterTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun format(at: LocalDateTime, is24Hour: Boolean = false) = ReminderTimeFormatter.formatWhen(
        at = ZonedDateTime.of(at, KOLKATA),
        today = today,
        is24Hour = is24Hour,
        locale = Locale.UK,
        todayLabel = "Today",
        tomorrowLabel = "Tomorrow",
    )

    @Test
    fun `today in 12-hour format`() {
        assertEquals("Today · 8:00 pm", format(LocalDateTime.of(2026, 11, 30, 20, 0)))
    }

    @Test
    fun `tomorrow in 24-hour format`() {
        assertEquals("Tomorrow · 09:05", format(LocalDateTime.of(2026, 12, 1, 9, 5), is24Hour = true))
    }

    @Test
    fun `later this year shows weekday and date`() {
        assertEquals("Fri, 4 Dec · 7:00 am", format(LocalDateTime.of(2026, 12, 4, 7, 0)))
    }

    @Test
    fun `next year includes the year`() {
        assertEquals("Fri, 1 Jan 2027 · 7:00 am", format(LocalDateTime.of(2027, 1, 1, 7, 0)))
    }
}
