package com.dharmadev.voicereminder.parse

import com.dharmadev.voicereminder.domain.TimeAnchor
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Outcome of parsing one spoken sentence. The parser never guesses: anything uncertain comes back as a
 * [TimeResolution] other than [TimeResolution.Resolved], and the review screen asks the user.
 */
data class ParseResult(
    /** The recognised sentence, kept so the user can see and correct a bad transcription. */
    val transcript: String,
    /** What to remember, or null when nothing but time words were spoken. */
    val title: String?,
    val time: TimeResolution,
) {
    val isComplete: Boolean get() = title != null && time is TimeResolution.Resolved
}

sealed interface TimeResolution {

    /** A single, future date-time. */
    data class Resolved(val at: ZonedDateTime, val anchor: TimeAnchor) : TimeResolution

    /** No clock time was spoken. [date] is set when a day was ("tomorrow", "on Friday") so the UI can pre-fill it. */
    data class Missing(val date: LocalDate?) : TimeResolution

    /** E.g. "at 7" with no AM/PM or part-of-day context. Both options are in the future. */
    data class AmbiguousMeridiem(val am: ZonedDateTime, val pm: ZonedDateTime) : TimeResolution

    /** The spoken time has already passed. [suggestion] is the likely intended time (e.g. tomorrow), if any. */
    data class InPast(val requested: ZonedDateTime, val suggestion: ZonedDateTime?) : TimeResolution

    /** More than one different time was spoken. [options] are the future candidates, earliest first. */
    data class Multiple(val options: List<ZonedDateTime>) : TimeResolution
}
