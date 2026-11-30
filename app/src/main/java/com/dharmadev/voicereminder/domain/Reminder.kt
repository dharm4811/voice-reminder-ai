package com.dharmadev.voicereminder.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** What plays when a reminder rings. Stored per reminder so changing the global default never alters existing ones. */
enum class SoundMode { SPEAK_TITLE, DEFAULT_RINGTONE }

/**
 * How a reminder's time behaves when the device time zone changes.
 *
 * - [WALL_CLOCK]: "at 8 PM" stays 8 PM local time in the new zone.
 * - [FIXED_INSTANT]: "in 30 minutes" keeps the same absolute moment.
 */
enum class TimeAnchor { WALL_CLOCK, FIXED_INSTANT }

enum class ReminderStatus { SCHEDULED, RINGING, SNOOZED, DONE, MISSED }

data class Reminder(
    val id: Long = 0,
    val title: String,
    /** The authoritative scheduled moment. */
    val triggerAt: Instant,
    /** Zone the reminder was scheduled in; keeps [TimeAnchor.WALL_CLOCK] reminders at the same local time. */
    val zoneId: ZoneId,
    val timeAnchor: TimeAnchor,
    val enabled: Boolean,
    val soundMode: SoundMode,
    /** Null means the system default alarm sound. */
    val ringtoneUri: String?,
    val vibrate: Boolean,
    val snoozeDurationMinutes: Int,
    val spokenAlarmDurationSeconds: Int,
    val snoozedUntil: Instant? = null,
    val lastFiredAt: Instant? = null,
    /** How often the current occurrence was snoozed automatically after ringing unanswered. */
    val autoSnoozeCount: Int = 0,
    val status: ReminderStatus = ReminderStatus.SCHEDULED,
    /** Reserved for recurrence; always null in the MVP (one-time reminders). */
    val repeatRule: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    /** When the alarm should next go off: a pending snooze wins over the original time. */
    val nextFireAt: Instant get() = snoozedUntil ?: triggerAt

    fun scheduledLocal(): ZonedDateTime = triggerAt.atZone(zoneId)

    /** True when the reminder can still ring in the future. */
    fun isUpcoming(now: Instant): Boolean =
        enabled &&
            (status == ReminderStatus.SCHEDULED || status == ReminderStatus.SNOOZED) &&
            nextFireAt.isAfter(now)

    /**
     * Returns this reminder adjusted for a device time-zone change to [newZone].
     * Wall-clock reminders keep their local date and time; fixed-instant reminders keep their moment.
     */
    fun reanchoredTo(newZone: ZoneId): Reminder {
        if (newZone == zoneId) return this
        return when (timeAnchor) {
            TimeAnchor.FIXED_INSTANT -> copy(zoneId = newZone)
            TimeAnchor.WALL_CLOCK -> copy(
                triggerAt = triggerAt.atZone(zoneId).toLocalDateTime().atZone(newZone).toInstant(),
                zoneId = newZone,
            )
        }
    }
}
