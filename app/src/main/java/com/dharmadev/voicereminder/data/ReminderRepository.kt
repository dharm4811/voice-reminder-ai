package com.dharmadev.voicereminder.data

import com.dharmadev.voicereminder.data.db.ReminderDao
import com.dharmadev.voicereminder.data.db.toDomain
import com.dharmadev.voicereminder.data.db.toEntity
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.ZonedDateTime

/**
 * Single entry point for reminder persistence. Reminders are always written to the database before any alarm is
 * armed (alarm scheduling is added in Phase 3 and will hook into these methods).
 */
class ReminderRepository(
    private val dao: ReminderDao,
    private val timeSource: TimeSource,
) {

    fun observeReminders(): Flow<List<Reminder>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    suspend fun get(id: Long): Reminder? = dao.getById(id)?.toDomain()

    /** Creates a new enabled reminder, copying per-reminder defaults from [settings]. Returns its id. */
    suspend fun create(
        title: String,
        triggerAt: ZonedDateTime,
        timeAnchor: TimeAnchor,
        soundMode: SoundMode,
        settings: AppSettings,
    ): Long {
        val now = timeSource.now()
        val reminder = Reminder(
            title = title,
            triggerAt = triggerAt.toInstant(),
            zoneId = triggerAt.zone,
            timeAnchor = timeAnchor,
            enabled = true,
            soundMode = soundMode,
            ringtoneUri = settings.defaultRingtoneUri,
            vibrate = settings.vibrate,
            snoozeDurationMinutes = settings.snoozeDurationMinutes,
            spokenAlarmDurationSeconds = settings.spokenAlarmDurationSeconds,
            createdAt = now,
            updatedAt = now,
        )
        return dao.insert(reminder.toEntity())
    }

    /**
     * Applies user edits. A new time means a fresh one-time occurrence: any pending snooze is cleared and the
     * reminder is re-enabled.
     *
     * @return false if the reminder no longer exists.
     */
    suspend fun update(
        id: Long,
        title: String,
        triggerAt: ZonedDateTime,
        timeAnchor: TimeAnchor,
        soundMode: SoundMode,
    ): Boolean {
        val existing = dao.getById(id)?.toDomain() ?: return false
        val updated = existing.copy(
            title = title,
            triggerAt = triggerAt.toInstant(),
            zoneId = triggerAt.zone,
            timeAnchor = timeAnchor,
            soundMode = soundMode,
            enabled = true,
            status = ReminderStatus.SCHEDULED,
            snoozedUntil = null,
            updatedAt = timeSource.now(),
        )
        return dao.update(updated.toEntity()) > 0
    }

    suspend fun setEnabled(id: Long, enabled: Boolean): Boolean =
        dao.setEnabled(id, enabled, timeSource.now().toEpochMilli()) > 0

    suspend fun delete(id: Long): Boolean = dao.deleteById(id) > 0
}
