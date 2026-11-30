package com.dharmadev.voicereminder.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The user-editable part of a reminder, as shown on the create/edit (and later, voice review) screen. */
data class ReminderDraft(
    val title: String,
    val date: LocalDate,
    val time: LocalTime,
    val soundMode: SoundMode,
    val timeAnchor: TimeAnchor = TimeAnchor.WALL_CLOCK,
)

sealed interface DraftValidation {
    data class Valid(val title: String, val triggerAt: ZonedDateTime) : DraftValidation
    data object BlankTitle : DraftValidation
    data object NotInFuture : DraftValidation
}

private val WHITESPACE = Regex("\\s+")

/**
 * Validates a draft against the current moment. Never "fixes" a past time silently:
 * the caller must ask the user to pick another time.
 *
 * Local times inside a daylight-saving gap resolve forward, per [ZonedDateTime.of].
 */
fun ReminderDraft.validate(now: Instant, zone: ZoneId): DraftValidation {
    val cleanTitle = title.trim().replace(WHITESPACE, " ")
    if (cleanTitle.isEmpty()) return DraftValidation.BlankTitle
    val at = ZonedDateTime.of(date, time.withSecond(0).withNano(0), zone)
    if (!at.toInstant().isAfter(now)) return DraftValidation.NotInFuture
    return DraftValidation.Valid(cleanTitle, at)
}
