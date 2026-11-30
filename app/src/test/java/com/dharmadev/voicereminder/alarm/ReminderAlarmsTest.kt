package com.dharmadev.voicereminder.alarm

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.db.AppDatabase
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.testutil.FakeTimeSource
import com.dharmadev.voicereminder.testutil.KOLKATA
import com.dharmadev.voicereminder.testutil.NEW_YORK
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZonedDateTime

private class FakeArming : AlarmArming {
    val armed = mutableMapOf<Long, Instant>()
    override fun canScheduleExact() = true
    override fun schedule(reminder: Reminder) {
        armed[reminder.id] = reminder.nextFireAt
    }
    override fun cancel(reminderId: Long) {
        armed.remove(reminderId)
    }
}

@RunWith(AndroidJUnit4::class)
class ReminderAlarmsTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: ReminderRepository
    private lateinit var arming: FakeArming
    private lateinit var time: FakeTimeSource
    private lateinit var alarms: ReminderAlarms

    private val start = Instant.parse("2026-11-30T04:30:00Z") // 10:00 IST
    private val eightPm = ZonedDateTime.of(2026, 11, 30, 20, 0, 0, 0, KOLKATA)
    private val settings = AppSettings(snoozeDurationMinutes = 10)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        time = FakeTimeSource(start)
        repository = ReminderRepository(db.reminderDao(), time)
        arming = FakeArming()
        alarms = ReminderAlarms(repository, arming, time)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun create(at: ZonedDateTime = eightPm) =
        alarms.create("Take my protein shake", at, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)

    @Test
    fun `create persists then arms one alarm`() = runTest {
        val id = create()
        assertEquals(mapOf(id to eightPm.toInstant()), arming.armed)
    }

    @Test
    fun `edit re-arms at the new time, disable and delete cancel`() = runTest {
        val id = create()
        val nine = eightPm.plusHours(1)
        alarms.update(id, "Shake", nine, TimeAnchor.WALL_CLOCK, SoundMode.DEFAULT_RINGTONE)
        assertEquals(nine.toInstant(), arming.armed[id])

        alarms.setEnabled(id, false)
        assertFalse(arming.armed.containsKey(id))

        alarms.setEnabled(id, true)
        assertEquals(nine.toInstant(), arming.armed[id])

        alarms.delete(id)
        assertFalse(arming.armed.containsKey(id))
        assertNull(repository.get(id))
    }

    @Test
    fun `firing marks the reminder ringing and a stale alarm is ignored`() = runTest {
        val id = create()
        time.instant = eightPm.toInstant()

        assertEquals(FireAction.IGNORE, alarms.onFired(id, eightPm.minusHours(1).toInstant()).action)
        val fired = alarms.onFired(id, eightPm.toInstant())

        assertEquals(FireAction.RING, fired.action)
        assertEquals(ReminderStatus.RINGING, repository.get(id)!!.status)
        assertEquals(eightPm.toInstant(), repository.get(id)!!.lastFiredAt)
        // A duplicate delivery of the same alarm must not ring twice.
        assertEquals(FireAction.IGNORE, alarms.onFired(id, eightPm.toInstant()).action)
    }

    @Test
    fun `dismiss completes and cancels`() = runTest {
        val id = create()
        time.instant = eightPm.toInstant()
        alarms.onFired(id, eightPm.toInstant())

        alarms.dismiss(id)

        assertEquals(ReminderStatus.DONE, repository.get(id)!!.status)
        assertFalse(arming.armed.containsKey(id))
    }

    @Test
    fun `snooze re-arms after the reminder's snooze duration and rings again`() = runTest {
        val id = create()
        time.instant = eightPm.toInstant().plusSeconds(20)
        alarms.onFired(id, eightPm.toInstant())

        val snoozed = alarms.snooze(id)!!

        val expected = time.instant.plusSeconds(10 * 60)
        assertEquals(ReminderStatus.SNOOZED, snoozed.status)
        assertEquals(expected, snoozed.snoozedUntil)
        assertEquals(expected, arming.armed[id])

        time.instant = expected
        assertEquals(FireAction.RING, alarms.onFired(id, expected).action)
    }

    @Test
    fun `answers for a reminder that is not ringing change nothing`() = runTest {
        val id = create()
        assertNull(alarms.dismiss(id))
        assertNull(alarms.snooze(id))
        assertEquals(ReminderStatus.SCHEDULED, repository.get(id)!!.status)
    }

    @Test
    fun `unanswered alarm snoozes itself once, rings again, then is missed`() = runTest {
        val id = create()
        time.instant = eightPm.toInstant()
        alarms.onFired(id, eightPm.toInstant())

        // First time nobody answers: automatic snooze for the reminder's snooze duration (10 min here).
        time.instant = eightPm.toInstant().plusSeconds(180)
        val first = alarms.onUnanswered(id) as ReminderAlarms.Unanswered.AutoSnoozed
        val again = time.instant.plusSeconds(10 * 60)
        assertEquals(ReminderStatus.SNOOZED, first.reminder.status)
        assertEquals(again, first.reminder.snoozedUntil)
        assertEquals(1, first.reminder.autoSnoozeCount)
        assertEquals(again, arming.armed[id])

        // It rings again at the snooze time…
        time.instant = again
        assertEquals(FireAction.RING, alarms.onFired(id, again).action)

        // …and if still unanswered it stops for good.
        time.instant = again.plusSeconds(180)
        val second = alarms.onUnanswered(id) as ReminderAlarms.Unanswered.Missed
        assertEquals(ReminderStatus.MISSED, second.reminder.status)
        assertFalse(arming.armed.containsKey(id))
    }

    @Test
    fun `answering after the automatic snooze still works, and editing resets the allowance`() = runTest {
        val id = create()
        time.instant = eightPm.toInstant()
        alarms.onFired(id, eightPm.toInstant())
        time.instant = time.instant.plusSeconds(180)
        val snoozedUntil = (alarms.onUnanswered(id) as ReminderAlarms.Unanswered.AutoSnoozed).reminder.snoozedUntil!!
        time.instant = snoozedUntil
        alarms.onFired(id, snoozedUntil)

        assertEquals(ReminderStatus.DONE, alarms.dismiss(id)!!.status)

        alarms.update(id, "Again", eightPm.plusDays(1), TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE)
        assertEquals(0, repository.get(id)!!.autoSnoozeCount)
    }

    @Test
    fun `unanswered report for a reminder that is no longer ringing does nothing`() = runTest {
        val id = create()
        assertNull(alarms.onUnanswered(id))
        assertEquals(ReminderStatus.SCHEDULED, repository.get(id)!!.status)
    }

    @Test
    fun `sync re-arms upcoming and recently due, reports long-overdue as missed`() = runTest {
        val upcoming = create(eightPm)
        val recent = create(eightPm.minusHours(10).minusMinutes(5)) // 09:55 IST, 5 min ago
        val overdue = create(eightPm.minusHours(11)) // 09:00 IST, 1 h ago
        val done = create(eightPm.plusHours(1))
        repository.modify(done) { it.copy(status = ReminderStatus.DONE) }
        arming.armed.clear()

        val missed = alarms.syncAll()

        assertEquals(listOf(overdue), missed.map { it.id })
        assertEquals(ReminderStatus.MISSED, repository.get(overdue)!!.status)
        assertEquals(setOf(upcoming, recent), arming.armed.keys)

        // Idempotent: a second run changes nothing.
        assertEquals(emptyList<Reminder>(), alarms.syncAll())
        assertEquals(setOf(upcoming, recent), arming.armed.keys)
    }

    @Test
    fun `time-zone change keeps wall-clock reminders at the same local time`() = runTest {
        val id = create(eightPm)
        time.zoneId = NEW_YORK

        alarms.syncAll()

        val moved = repository.get(id)!!
        val expected = ZonedDateTime.of(2026, 11, 30, 20, 0, 0, 0, NEW_YORK).toInstant()
        assertEquals(expected, moved.triggerAt)
        assertEquals(NEW_YORK, moved.zoneId)
        assertEquals(expected, arming.armed[id])
    }

    @Test
    fun `time-zone change keeps relative reminders at the same moment`() = runTest {
        val inThirty = ZonedDateTime.ofInstant(start.plusSeconds(30 * 60), KOLKATA)
        val id = alarms.create("Washing machine", inThirty, TimeAnchor.FIXED_INSTANT, SoundMode.SPEAK_TITLE, settings)
        time.zoneId = NEW_YORK

        alarms.syncAll()

        assertEquals(inThirty.toInstant(), repository.get(id)!!.triggerAt)
        assertEquals(inThirty.toInstant(), arming.armed[id])
    }

    @Test
    fun `finished reminders are not moved by a time-zone change`() = runTest {
        val id = create(eightPm)
        repository.modify(id) { it.copy(status = ReminderStatus.DONE) }
        time.zoneId = NEW_YORK

        alarms.syncAll()

        assertEquals(KOLKATA, repository.get(id)!!.zoneId)
        assertEquals(eightPm.toInstant(), repository.get(id)!!.triggerAt)
    }

    @Test
    fun `concurrent syncs report each missed reminder once`() = runTest {
        create(eightPm.minusHours(11)) // 1 h overdue

        val results = listOf(async { alarms.syncAll() }, async { alarms.syncAll() }).awaitAll()

        assertEquals(1, results.sumOf { it.size })
    }
}
