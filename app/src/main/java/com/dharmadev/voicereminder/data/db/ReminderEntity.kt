package com.dharmadev.voicereminder.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.ReminderStatus
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import java.time.Instant
import java.time.ZoneId

/**
 * Room row for a reminder. Times are epoch milliseconds (UTC) plus a zone id, never formatted strings.
 * The auto-generated id uses SQLite AUTOINCREMENT, so ids are never reused; they double as alarm identities.
 */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerAtUtcMillis: Long,
    val zoneId: String,
    val timeAnchor: TimeAnchor,
    val enabled: Boolean,
    val soundMode: SoundMode,
    val ringtoneUri: String?,
    val vibrate: Boolean,
    val snoozeDurationMinutes: Int,
    val spokenAlarmDurationSeconds: Int,
    val snoozedUntilUtcMillis: Long?,
    val lastFiredAtUtcMillis: Long?,
    /** Times this occurrence was snoozed automatically because nobody answered (added in schema v2). */
    @ColumnInfo(defaultValue = "0") val autoSnoozeCount: Int,
    val status: ReminderStatus,
    val repeatRule: String?,
    val createdAtUtcMillis: Long,
    val updatedAtUtcMillis: Long,
)

fun ReminderEntity.toDomain(): Reminder = Reminder(
    id = id,
    title = title,
    triggerAt = Instant.ofEpochMilli(triggerAtUtcMillis),
    zoneId = ZoneId.of(zoneId),
    timeAnchor = timeAnchor,
    enabled = enabled,
    soundMode = soundMode,
    ringtoneUri = ringtoneUri,
    vibrate = vibrate,
    snoozeDurationMinutes = snoozeDurationMinutes,
    spokenAlarmDurationSeconds = spokenAlarmDurationSeconds,
    snoozedUntil = snoozedUntilUtcMillis?.let(Instant::ofEpochMilli),
    lastFiredAt = lastFiredAtUtcMillis?.let(Instant::ofEpochMilli),
    autoSnoozeCount = autoSnoozeCount,
    status = status,
    repeatRule = repeatRule,
    createdAt = Instant.ofEpochMilli(createdAtUtcMillis),
    updatedAt = Instant.ofEpochMilli(updatedAtUtcMillis),
)

fun Reminder.toEntity(): ReminderEntity = ReminderEntity(
    id = id,
    title = title,
    triggerAtUtcMillis = triggerAt.toEpochMilli(),
    zoneId = zoneId.id,
    timeAnchor = timeAnchor,
    enabled = enabled,
    soundMode = soundMode,
    ringtoneUri = ringtoneUri,
    vibrate = vibrate,
    snoozeDurationMinutes = snoozeDurationMinutes,
    spokenAlarmDurationSeconds = spokenAlarmDurationSeconds,
    snoozedUntilUtcMillis = snoozedUntil?.toEpochMilli(),
    lastFiredAtUtcMillis = lastFiredAt?.toEpochMilli(),
    autoSnoozeCount = autoSnoozeCount,
    status = status,
    repeatRule = repeatRule,
    createdAtUtcMillis = createdAt.toEpochMilli(),
    updatedAtUtcMillis = updatedAt.toEpochMilli(),
)
