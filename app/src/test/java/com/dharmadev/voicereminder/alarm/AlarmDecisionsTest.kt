package com.dharmadev.voicereminder.alarm

import com.dharmadev.voicereminder.alarm.AlarmDecisions.SyncAction
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.testutil.reminder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class AlarmDecisionsTest {

    private val due = Instant.parse("2026-11-30T14:30:00Z")
    private val r = reminder(due)

    @Test
    fun `rings when due alarm matches stored time`() {
        assertEquals(FireAction.RING, AlarmDecisions.onFire(r, due, due))
        assertEquals(FireAction.RING, AlarmDecisions.onFire(r, due, due.plusSeconds(29 * 60)))
    }

    @Test
    fun `ignores deleted, disabled, answered and stale alarms`() {
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(null, due, due))
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(r.copy(enabled = false), due, due))
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(r.copy(status = ReminderStatus.DONE), due, due))
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(r.copy(status = ReminderStatus.RINGING), due, due))
        // Edited to a later time after this alarm was armed.
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(r.copy(triggerAt = due.plusSeconds(3600)), due, due))
    }

    @Test
    fun `snoozed alarm rings at snooze time only`() {
        val snoozeUntil = due.plusSeconds(600)
        val snoozed = r.copy(status = ReminderStatus.SNOOZED, snoozedUntil = snoozeUntil)
        assertEquals(FireAction.RING, AlarmDecisions.onFire(snoozed, snoozeUntil, snoozeUntil))
        assertEquals(FireAction.IGNORE, AlarmDecisions.onFire(snoozed, due, snoozeUntil))
    }

    @Test
    fun `very late delivery is recorded as missed`() {
        assertEquals(FireAction.MISSED, AlarmDecisions.onFire(r, due, due.plusSeconds(31 * 60)))
    }

    @Test
    fun `sync arms upcoming and recently due, misses long overdue`() {
        assertEquals(SyncAction.ARM, AlarmDecisions.onSync(r, due.minusSeconds(60)))
        assertEquals(SyncAction.ARM, AlarmDecisions.onSync(r, due.plusSeconds(5 * 60)))
        assertEquals(SyncAction.MARK_MISSED, AlarmDecisions.onSync(r, due.plusSeconds(31 * 60)))
        assertEquals(SyncAction.CANCEL, AlarmDecisions.onSync(r.copy(enabled = false), due))
        assertEquals(SyncAction.CANCEL, AlarmDecisions.onSync(r.copy(status = ReminderStatus.DONE), due))
        assertEquals(SyncAction.CANCEL, AlarmDecisions.onSync(r.copy(status = ReminderStatus.MISSED), due))
    }

    @Test
    fun `sync leaves a live ringing alarm alone but recovers an interrupted one`() {
        val ringing = r.copy(status = ReminderStatus.RINGING, lastFiredAt = due, spokenAlarmDurationSeconds = 300)
        assertEquals(SyncAction.LEAVE, AlarmDecisions.onSync(ringing, due.plusSeconds(200)))
        assertEquals(SyncAction.LEAVE, AlarmDecisions.onSync(ringing, due.plusSeconds(300 + 60)))
        assertEquals(SyncAction.MARK_MISSED, AlarmDecisions.onSync(ringing, due.plusSeconds(300 + 180)))
    }
}
