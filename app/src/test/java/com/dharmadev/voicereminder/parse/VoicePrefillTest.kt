package com.dharmadev.voicereminder.parse

import com.dharmadev.voicereminder.domain.TimeAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class VoicePrefillTest {

    private val ist = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 11, 30, 10, 0, 42, 0, ist)
    private val parser = ReminderParser()

    private fun prefill(text: String) = parser.parse(text, now).toPrefill(now.toLocalDate())

    @Test
    fun `resolved wall-clock time is ready to save`() {
        val p = prefill("Remind me at 8 PM to take my protein shake")
        assertEquals("Take my protein shake", p.title)
        assertEquals(LocalDate.of(2026, 11, 30), p.date)
        assertEquals(LocalTime.of(20, 0), p.time)
        assertEquals(TimeAnchor.WALL_CLOCK, p.anchor)
        assertNull(p.exactAt)
        assertEquals(TimeQuestion.None, p.question)
        assertEquals("Remind me at 8 PM to take my protein shake", p.transcript)
    }

    @Test
    fun `relative time keeps the exact moment`() {
        val p = prefill("In 30 minutes, remind me to switch off the washing machine")
        assertEquals(TimeAnchor.FIXED_INSTANT, p.anchor)
        assertEquals(now.plusMinutes(30), p.exactAt)
        assertEquals(LocalTime.of(10, 30), p.time)
    }

    @Test
    fun `missing time leaves time unset and keeps a spoken day`() {
        val p = prefill("remind me tomorrow to call the plumber")
        assertNull(p.time)
        assertEquals(LocalDate.of(2026, 12, 1), p.date)
        assertEquals(TimeQuestion.MissingTime, p.question)
    }

    @Test
    fun `am or pm offers both and sets no time`() {
        val p = prefill("remind me at 7 to go for a walk")
        assertNull(p.time)
        assertEquals(TimeQuestion.AmOrPm, p.question)
        assertEquals(
            listOf(
                ZonedDateTime.of(2026, 12, 1, 7, 0, 0, 0, ist),
                ZonedDateTime.of(2026, 11, 30, 19, 0, 0, 0, ist),
            ),
            p.choices.map { it.at },
        )
    }

    @Test
    fun `past time offers tomorrow`() {
        val p = prefill("remind me at 8 am to take vitamins")
        assertNull(p.time)
        assertEquals(TimeQuestion.InPast(ZonedDateTime.of(2026, 11, 30, 8, 0, 0, 0, ist)), p.question)
        assertEquals(listOf(ZonedDateTime.of(2026, 12, 1, 8, 0, 0, 0, ist)), p.choices.map { it.at })
    }

    @Test
    fun `several times offers each`() {
        val p = prefill("remind me at 5 pm or 6 pm to call")
        assertEquals(TimeQuestion.Several, p.question)
        assertEquals(2, p.choices.size)
    }

    @Test
    fun `no title gives an empty title for the user to fill`() {
        assertEquals("", prefill("remind me at 8 pm").title)
    }
}
