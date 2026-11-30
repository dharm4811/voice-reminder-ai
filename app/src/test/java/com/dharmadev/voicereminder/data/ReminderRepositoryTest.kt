package com.dharmadev.voicereminder.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dharmadev.voicereminder.data.db.AppDatabase
import com.dharmadev.voicereminder.data.db.ReminderDao
import com.dharmadev.voicereminder.data.db.toDomain
import com.dharmadev.voicereminder.data.db.toEntity
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.testutil.FakeTimeSource
import com.dharmadev.voicereminder.testutil.KOLKATA
import com.dharmadev.voicereminder.testutil.reminder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class ReminderRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ReminderDao
    private lateinit var time: FakeTimeSource
    private lateinit var repository: ReminderRepository

    private val eightPm = ZonedDateTime.of(LocalDateTime.of(2026, 11, 30, 20, 0), KOLKATA)
    private val settings = AppSettings(
        defaultRingtoneUri = "content://media/alarm/1",
        snoozeDurationMinutes = 5,
        spokenAlarmDurationSeconds = 180,
        vibrate = false,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        dao = db.reminderDao()
        time = FakeTimeSource(Instant.parse("2026-11-30T10:00:00Z"))
        repository = ReminderRepository(dao, time)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `create persists reminder with per-reminder copies of settings`() = runTest {
        val id = repository.create("Take my protein shake", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)

        val saved = repository.get(id)!!
        assertEquals("Take my protein shake", saved.title)
        assertEquals(eightPm.toInstant(), saved.triggerAt)
        assertEquals(KOLKATA, saved.zoneId)
        assertEquals(SoundMode.SPEAK_TITLE, saved.soundMode)
        assertEquals("content://media/alarm/1", saved.ringtoneUri)
        assertEquals(5, saved.snoozeDurationMinutes)
        assertEquals(180, saved.spokenAlarmDurationSeconds)
        assertFalse(saved.vibrate)
        assertTrue(saved.enabled)
        assertEquals(ReminderStatus.SCHEDULED, saved.status)
        assertEquals(time.instant, saved.createdAt)
    }

    @Test
    fun `entity mapping round-trips every field`() {
        val original = reminder(eightPm.toInstant()).copy(
            id = 7,
            snoozedUntil = Instant.parse("2026-11-30T15:00:00Z"),
            lastFiredAt = Instant.parse("2026-11-30T14:30:00Z"),
            status = ReminderStatus.SNOOZED,
            ringtoneUri = "content://x",
            repeatRule = "FREQ=DAILY",
        )
        assertEquals(original, original.toEntity().toDomain())
    }

    @Test
    fun `update changes fields, clears snooze and re-enables`() = runTest {
        val id = repository.create("Old", eightPm, TimeAnchor.FIXED_INSTANT, SoundMode.SPEAK_TITLE, settings)
        val stale = repository.get(id)!!.copy(
            enabled = false,
            status = ReminderStatus.SNOOZED,
            snoozedUntil = Instant.parse("2026-11-30T15:00:00Z"),
        )
        dao.update(stale.toEntity())
        time.instant = time.instant.plusSeconds(60)

        val newTime = eightPm.plusDays(1)
        assertTrue(repository.update(id, "New", newTime, TimeAnchor.WALL_CLOCK, SoundMode.DEFAULT_RINGTONE))

        val updated = repository.get(id)!!
        assertEquals("New", updated.title)
        assertEquals(newTime.toInstant(), updated.triggerAt)
        assertEquals(TimeAnchor.WALL_CLOCK, updated.timeAnchor)
        assertEquals(SoundMode.DEFAULT_RINGTONE, updated.soundMode)
        assertTrue(updated.enabled)
        assertEquals(ReminderStatus.SCHEDULED, updated.status)
        assertNull(updated.snoozedUntil)
        assertEquals(time.instant, updated.updatedAt)
        assertNotEquals(updated.createdAt, updated.updatedAt)
    }

    @Test
    fun `update of missing reminder returns false`() = runTest {
        assertFalse(repository.update(999, "x", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE))
    }

    @Test
    fun `setEnabled and delete affect only the target reminder`() = runTest {
        val a = repository.create("A", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        val b = repository.create("B", eightPm.plusHours(1), TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)

        assertTrue(repository.setEnabled(a, false))
        assertFalse(repository.get(a)!!.enabled)
        assertTrue(repository.get(b)!!.enabled)

        assertTrue(repository.delete(a))
        assertNull(repository.get(a))
        assertFalse(repository.delete(a))
        assertEquals(listOf(b), repository.observeReminders().first().map { it.id })
    }

    @Test
    fun `list is ordered by next fire time, snooze included`() = runTest {
        val late = repository.create("Late", eightPm.plusHours(2), TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        val early = repository.create("Early", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        val snoozedPastLate = repository.get(early)!!.copy(
            status = ReminderStatus.SNOOZED,
            snoozedUntil = eightPm.plusHours(3).toInstant(),
        )
        dao.update(snoozedPastLate.toEntity())

        assertEquals(listOf(late, early), repository.observeReminders().first().map { it.id })
    }

    @Test
    fun `ids are never reused after delete`() = runTest {
        val first = repository.create("A", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        repository.delete(first)
        val second = repository.create("B", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        assertTrue(second > first)
    }

    @Test
    fun `getActive returns only enabled scheduled or snoozed reminders`() = runTest {
        val active = repository.create("Active", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        val disabled = repository.create("Off", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        val done = repository.create("Done", eightPm, TimeAnchor.WALL_CLOCK, SoundMode.SPEAK_TITLE, settings)
        repository.setEnabled(disabled, false)
        dao.update(repository.get(done)!!.copy(status = ReminderStatus.DONE).toEntity())

        assertEquals(listOf(active), dao.getActive().map { it.id })
    }
}
