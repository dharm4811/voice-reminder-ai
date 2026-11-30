package com.dharmadev.voicereminder.testutil

import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.util.TimeSource
import java.time.Instant
import java.time.ZoneId

val KOLKATA: ZoneId = ZoneId.of("Asia/Kolkata")
val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
val LONDON: ZoneId = ZoneId.of("Europe/London")

class FakeTimeSource(var instant: Instant, var zoneId: ZoneId = KOLKATA) : TimeSource {
    override fun now(): Instant = instant
    override fun zone(): ZoneId = zoneId
}

fun reminder(
    triggerAt: Instant,
    zoneId: ZoneId = KOLKATA,
    anchor: TimeAnchor = TimeAnchor.WALL_CLOCK,
    title: String = "Take my protein shake",
) = Reminder(
    title = title,
    triggerAt = triggerAt,
    zoneId = zoneId,
    timeAnchor = anchor,
    enabled = true,
    soundMode = SoundMode.SPEAK_TITLE,
    ringtoneUri = null,
    vibrate = true,
    snoozeDurationMinutes = 10,
    spokenAlarmDurationSeconds = 300,
    createdAt = Instant.parse("2026-11-01T00:00:00Z"),
    updatedAt = Instant.parse("2026-11-01T00:00:00Z"),
)
