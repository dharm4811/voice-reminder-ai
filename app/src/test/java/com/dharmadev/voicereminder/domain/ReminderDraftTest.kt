package com.dharmadev.voicereminder.domain

import com.dharmadev.voicereminder.testutil.KOLKATA
import com.dharmadev.voicereminder.testutil.LONDON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

class ReminderDraftTest {

    private val now = ZonedDateTime.of(LocalDateTime.of(2026, 11, 30, 18, 0), KOLKATA).toInstant()
    private val today = LocalDate.of(2026, 11, 30)

    private fun draft(title: String = "Take my protein shake", date: LocalDate = today, time: LocalTime) =
        ReminderDraft(title, date, time, SoundMode.SPEAK_TITLE)

    @Test
    fun `future time with title is valid and title is normalised`() {
        val result = draft(title = "  take   my shake ", time = LocalTime.of(20, 0)).validate(now, KOLKATA)

        assertTrue(result is DraftValidation.Valid)
        result as DraftValidation.Valid
        assertEquals("take my shake", result.title)
        assertEquals(ZonedDateTime.of(LocalDateTime.of(2026, 11, 30, 20, 0), KOLKATA), result.triggerAt)
    }

    @Test
    fun `blank title is rejected`() {
        assertEquals(DraftValidation.BlankTitle, draft(title = "   ", time = LocalTime.of(20, 0)).validate(now, KOLKATA))
    }

    @Test
    fun `past time is rejected, not moved to tomorrow`() {
        assertEquals(DraftValidation.NotInFuture, draft(time = LocalTime.of(8, 0)).validate(now, KOLKATA))
    }

    @Test
    fun `exactly now is rejected`() {
        assertEquals(DraftValidation.NotInFuture, draft(time = LocalTime.of(18, 0)).validate(now, KOLKATA))
    }

    @Test
    fun `seconds are dropped from the scheduled time`() {
        val result = draft(time = LocalTime.of(20, 0, 42)).validate(now, KOLKATA) as DraftValidation.Valid
        assertEquals(0, result.triggerAt.second)
    }

    @Test
    fun `local time in DST gap resolves forward`() {
        val londonNow = ZonedDateTime.of(LocalDateTime.of(2027, 3, 27, 12, 0), LONDON).toInstant()
        val result = draft(date = LocalDate.of(2027, 3, 28), time = LocalTime.of(1, 30))
            .validate(londonNow, LONDON) as DraftValidation.Valid

        assertEquals(LocalTime.of(2, 30), result.triggerAt.toLocalTime())
    }
}
