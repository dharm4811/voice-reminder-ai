package com.dharmadev.voicereminder.domain

import com.dharmadev.voicereminder.testutil.KOLKATA
import com.dharmadev.voicereminder.testutil.LONDON
import com.dharmadev.voicereminder.testutil.NEW_YORK
import com.dharmadev.voicereminder.testutil.reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZonedDateTime

class ReminderTest {

    private val eightPmKolkata = ZonedDateTime.of(LocalDateTime.of(2026, 11, 30, 20, 0), KOLKATA).toInstant()

    @Test
    fun `wall-clock reminder keeps local time after time-zone change`() {
        val moved = reminder(eightPmKolkata, KOLKATA, TimeAnchor.WALL_CLOCK).reanchoredTo(NEW_YORK)

        assertEquals(LocalDateTime.of(2026, 11, 30, 20, 0), moved.triggerAt.atZone(NEW_YORK).toLocalDateTime())
        assertEquals(NEW_YORK, moved.zoneId)
    }

    @Test
    fun `fixed-instant reminder keeps its moment after time-zone change`() {
        val moved = reminder(eightPmKolkata, KOLKATA, TimeAnchor.FIXED_INSTANT).reanchoredTo(NEW_YORK)

        assertEquals(eightPmKolkata, moved.triggerAt)
        assertEquals(NEW_YORK, moved.zoneId)
    }

    @Test
    fun `reanchoring to the same zone is a no-op`() {
        val original = reminder(eightPmKolkata)
        assertSame(original, original.reanchoredTo(KOLKATA))
    }

    @Test
    fun `wall-clock reminder landing in a DST gap shifts forward`() {
        // 01:30 local in Kolkata, moved to London on the spring-forward night (01:00 -> 02:00 on 2027-03-28).
        val gapLocal = LocalDateTime.of(2027, 3, 28, 1, 30)
        val r = reminder(ZonedDateTime.of(gapLocal, KOLKATA).toInstant(), KOLKATA, TimeAnchor.WALL_CLOCK)

        val moved = r.reanchoredTo(LONDON)

        assertEquals(LocalDateTime.of(2027, 3, 28, 2, 30), moved.triggerAt.atZone(LONDON).toLocalDateTime())
    }

    @Test
    fun `snooze overrides trigger time for next fire`() {
        val snoozeUntil = eightPmKolkata.plusSeconds(600)
        val r = reminder(eightPmKolkata).copy(snoozedUntil = snoozeUntil, status = ReminderStatus.SNOOZED)
        assertEquals(snoozeUntil, r.nextFireAt)
    }

    @Test
    fun `isUpcoming requires enabled, active status and future fire time`() {
        val before = eightPmKolkata.minusSeconds(60)
        val after = eightPmKolkata.plusSeconds(60)
        val r = reminder(eightPmKolkata)

        assertTrue(r.isUpcoming(before))
        assertFalse(r.isUpcoming(after))
        assertFalse(r.isUpcoming(eightPmKolkata))
        assertFalse(r.copy(enabled = false).isUpcoming(before))
        assertFalse(r.copy(status = ReminderStatus.DONE).isUpcoming(before))
        assertTrue(r.copy(status = ReminderStatus.SNOOZED, snoozedUntil = after.plusSeconds(60)).isUpcoming(after))
    }

    @Test
    fun `isUpcoming is false for epoch reminder`() {
        assertFalse(reminder(Instant.EPOCH).isUpcoming(eightPmKolkata))
    }
}
