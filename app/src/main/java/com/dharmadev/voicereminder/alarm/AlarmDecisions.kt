package com.dharmadev.voicereminder.alarm

import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.ReminderStatus
import java.time.Duration
import java.time.Instant

enum class FireAction {
    /** Ring now. */
    RING,

    /** Stale or cancelled alarm (edited, disabled, deleted, already handled): do nothing. */
    IGNORE,

    /** Delivered so late (device off, deep Doze) that ringing now would be confusing: record as missed. */
    MISSED,
}

/** What an alarm should do when it fires or when alarms are re-synced. Pure, so it is unit-tested directly. */
object AlarmDecisions {

    /** An alarm nobody answers snoozes itself this many times, then is recorded as missed. */
    const val MAX_AUTO_SNOOZES = 1

    /** Alarms delivered up to this late still ring; later ones become "missed". */
    val LATE_LIMIT: Duration = Duration.ofMinutes(30)

    /** A reminder stuck in RINGING longer than its alarm duration plus this margin was interrupted (process death). */
    private val RINGING_GRACE: Duration = Duration.ofMinutes(2)

    /**
     * @param scheduledFor the fire time the alarm was armed with. If the reminder's current [Reminder.nextFireAt]
     * differs, the alarm is a leftover from before an edit or snooze and must not ring.
     */
    fun onFire(reminder: Reminder?, scheduledFor: Instant, now: Instant): FireAction {
        if (reminder == null || !reminder.enabled) return FireAction.IGNORE
        if (reminder.status != ReminderStatus.SCHEDULED && reminder.status != ReminderStatus.SNOOZED) {
            return FireAction.IGNORE
        }
        if (reminder.nextFireAt != scheduledFor) return FireAction.IGNORE
        if (Duration.between(scheduledFor, now) > LATE_LIMIT) return FireAction.MISSED
        return FireAction.RING
    }

    enum class SyncAction { ARM, CANCEL, MARK_MISSED, LEAVE }

    /**
     * Used when re-arming everything (app start; later also boot and time changes). Alarms whose time passed only
     * recently are re-armed: AlarmManager then fires them immediately, so a short outage does not lose a reminder.
     */
    fun onSync(reminder: Reminder, now: Instant): SyncAction = when (reminder.status) {
        ReminderStatus.RINGING -> {
            val ringingSince = reminder.lastFiredAt ?: reminder.nextFireAt
            val deadline = ringingSince.plusSeconds(reminder.spokenAlarmDurationSeconds.toLong()).plus(RINGING_GRACE)
            if (now.isAfter(deadline)) SyncAction.MARK_MISSED else SyncAction.LEAVE
        }
        ReminderStatus.DONE, ReminderStatus.MISSED -> SyncAction.CANCEL
        ReminderStatus.SCHEDULED, ReminderStatus.SNOOZED -> when {
            !reminder.enabled -> SyncAction.CANCEL
            Duration.between(reminder.nextFireAt, now) > LATE_LIMIT -> SyncAction.MARK_MISSED
            else -> SyncAction.ARM
        }
    }
}
