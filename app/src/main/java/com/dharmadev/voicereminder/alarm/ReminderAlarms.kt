package com.dharmadev.voicereminder.alarm

import android.util.Log
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The one place that changes reminders AND their system alarms together, so the two never drift apart.
 * Every change is persisted first, then the alarm is armed or cancelled to match the stored state.
 */
class ReminderAlarms(
    private val repository: ReminderRepository,
    private val scheduler: AlarmArming,
    private val timeSource: TimeSource,
) {

    data class Fired(val action: FireAction, val reminder: Reminder?)

    private val syncLock = Mutex()

    suspend fun create(
        title: String,
        triggerAt: ZonedDateTime,
        timeAnchor: TimeAnchor,
        soundMode: SoundMode,
        settings: AppSettings,
    ): Long {
        val id = repository.create(title, triggerAt, timeAnchor, soundMode, settings)
        rearm(id)
        return id
    }

    suspend fun update(
        id: Long,
        title: String,
        triggerAt: ZonedDateTime,
        timeAnchor: TimeAnchor,
        soundMode: SoundMode,
    ): Boolean {
        val updated = repository.update(id, title, triggerAt, timeAnchor, soundMode)
        rearm(id)
        return updated
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        repository.setEnabled(id, enabled)
        rearm(id)
    }

    suspend fun delete(id: Long) {
        scheduler.cancel(id)
        repository.delete(id)
    }

    /** Called when an alarm goes off. Marks the reminder RINGING (or MISSED) when appropriate. */
    suspend fun onFired(id: Long, scheduledFor: Instant): Fired {
        val now = timeSource.now()
        val reminder = repository.get(id)
        return when (val action = AlarmDecisions.onFire(reminder, scheduledFor, now)) {
            FireAction.IGNORE -> Fired(action, reminder)
            FireAction.MISSED -> Fired(action, repository.modify(id) { it.copy(status = ReminderStatus.MISSED) })
            FireAction.RING -> Fired(
                action,
                repository.modify(id) {
                    it.copy(status = ReminderStatus.RINGING, lastFiredAt = now, snoozedUntil = null)
                },
            )
        }
    }

    /** Dismiss: the one-time reminder is done. Only applies to a reminder that is actually ringing. */
    suspend fun dismiss(id: Long): Reminder? {
        val result = repository.modifyIfRinging(id) { it.copy(status = ReminderStatus.DONE) }
        scheduler.cancel(id)
        return result
    }

    /** Snooze: rings again after the reminder's own snooze duration. */
    suspend fun snooze(id: Long): Reminder? {
        val now = timeSource.now()
        val snoozed = repository.modifyIfRinging(id) {
            it.copy(
                status = ReminderStatus.SNOOZED,
                snoozedUntil = now.plusSeconds(it.snoozeDurationMinutes * 60L),
            )
        } ?: return null
        scheduler.schedule(snoozed)
        return snoozed
    }

    sealed interface Unanswered {
        /** Snoozed automatically; rings again at [reminder]'s `snoozedUntil`. */
        data class AutoSnoozed(val reminder: Reminder) : Unanswered

        /** No automatic snoozes left: recorded as missed. */
        data class Missed(val reminder: Reminder) : Unanswered
    }

    /**
     * The alarm rang for its full duration (or was replaced by a newer one) without Dismiss or Snooze.
     * It snoozes itself up to [AlarmDecisions.MAX_AUTO_SNOOZES] times, then is recorded as missed.
     *
     * @return null if the reminder is not ringing any more (already answered, edited or deleted).
     */
    suspend fun onUnanswered(id: Long): Unanswered? {
        val now = timeSource.now()
        val current = repository.get(id)?.takeIf { it.status == ReminderStatus.RINGING } ?: return null
        if (current.autoSnoozeCount < AlarmDecisions.MAX_AUTO_SNOOZES) {
            val snoozed = repository.modify(id) {
                it.copy(
                    status = ReminderStatus.SNOOZED,
                    snoozedUntil = now.plusSeconds(it.snoozeDurationMinutes * 60L),
                    autoSnoozeCount = it.autoSnoozeCount + 1,
                )
            } ?: return null
            scheduler.schedule(snoozed)
            Log.i(TAG, "Unanswered alarm auto-snoozed: id=$id until=${snoozed.snoozedUntil} count=${snoozed.autoSnoozeCount}")
            return Unanswered.AutoSnoozed(snoozed)
        }
        val missed = repository.modify(id) { it.copy(status = ReminderStatus.MISSED) } ?: return null
        scheduler.cancel(id)
        Log.i(TAG, "Unanswered alarm given up after auto-snooze: id=$id")
        return Unanswered.Missed(missed)
    }

    /**
     * Brings every reminder and its system alarm in line with the current clock and time zone. Used on app start,
     * after reboot, app update, clock or time-zone changes, and exact-alarm permission changes.
     *
     * - Active wall-clock reminders follow a time-zone change ("8 PM" stays 8 PM local); fixed-instant ones keep
     *   their moment.
     * - Safe to call any number of times, including concurrently: runs are serialised, and each reminder has a
     *   single PendingIntent, so arming twice replaces rather than duplicates.
     *
     * @return reminders newly marked as missed, so the caller can tell the user (each is returned only once).
     */
    suspend fun syncAll(): List<Reminder> = syncLock.withLock {
        val now = timeSource.now()
        val zone = timeSource.zone()
        val missed = mutableListOf<Reminder>()
        for (stored in repository.getAll()) {
            val reminder = reanchorIfNeeded(stored, zone) ?: continue
            when (AlarmDecisions.onSync(reminder, now)) {
                AlarmDecisions.SyncAction.ARM -> scheduler.schedule(reminder)
                AlarmDecisions.SyncAction.CANCEL -> scheduler.cancel(reminder.id)
                AlarmDecisions.SyncAction.LEAVE -> Unit
                AlarmDecisions.SyncAction.MARK_MISSED -> {
                    scheduler.cancel(reminder.id)
                    repository.modify(reminder.id) { it.copy(status = ReminderStatus.MISSED) }?.let(missed::add)
                }
            }
        }
        Log.i(TAG, "Synced alarms: zone=$zone missed=${missed.size} exact=${scheduler.canScheduleExact()}")
        missed
    }

    /** Persists a time-zone move for a reminder that can still ring; returns the reminder to use (null if gone). */
    private suspend fun reanchorIfNeeded(reminder: Reminder, zone: ZoneId): Reminder? {
        val active = reminder.status == ReminderStatus.SCHEDULED || reminder.status == ReminderStatus.SNOOZED
        if (!active || reminder.zoneId == zone) return reminder
        val moved = reminder.reanchoredTo(zone)
        Log.i(
            TAG,
            "Time zone changed for reminder: id=${reminder.id} from=${reminder.zoneId} to=$zone " +
                "anchor=${reminder.timeAnchor} triggerAt=${moved.triggerAt}",
        )
        return repository.modify(reminder.id) { it.reanchoredTo(zone) }
    }

    private suspend fun rearm(id: Long) {
        val reminder = repository.get(id)
        if (reminder != null && reminder.isUpcoming(timeSource.now())) {
            scheduler.schedule(reminder)
        } else {
            scheduler.cancel(id)
        }
    }

    private suspend fun ReminderRepository.modifyIfRinging(id: Long, change: (Reminder) -> Reminder): Reminder? {
        val current = get(id) ?: return null
        if (current.status != ReminderStatus.RINGING) {
            Log.i(TAG, "Ignoring answer for reminder that is not ringing: id=$id status=${current.status}")
            return null
        }
        return modify(id, change)
    }

    private companion object {
        const val TAG = "ReminderAlarms"
    }
}
