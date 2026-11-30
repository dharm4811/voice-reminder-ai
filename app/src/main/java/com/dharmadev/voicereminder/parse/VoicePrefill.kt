package com.dharmadev.voicereminder.parse

import com.dharmadev.voicereminder.domain.TimeAnchor
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** What the review screen must ask before a voice reminder can be saved. */
sealed interface TimeQuestion {
    data object None : TimeQuestion

    /** No time was heard. */
    data object MissingTime : TimeQuestion

    /** "At 7": pick AM or PM from the choices. */
    data object AmOrPm : TimeQuestion

    /** The time said has already passed. */
    data class InPast(val requested: ZonedDateTime) : TimeQuestion

    /** More than one time was heard. */
    data object Several : TimeQuestion
}

data class TimeChoice(val at: ZonedDateTime, val anchor: TimeAnchor)

/**
 * Review-screen starting point for a parsed sentence. [time] is null whenever the user still has to choose one:
 * the screen will not save until they do, so a guessed time is never scheduled.
 */
data class VoicePrefill(
    val transcript: String,
    val title: String,
    val date: LocalDate,
    val time: LocalTime?,
    val anchor: TimeAnchor,
    /** For relative times ("in 30 minutes"): the exact moment, kept to the second unless the user edits it. */
    val exactAt: ZonedDateTime?,
    val question: TimeQuestion,
    val choices: List<TimeChoice>,
)

fun ParseResult.toPrefill(today: LocalDate): VoicePrefill {
    val base = VoicePrefill(
        transcript = transcript,
        title = title.orEmpty(),
        date = today,
        time = null,
        anchor = TimeAnchor.WALL_CLOCK,
        exactAt = null,
        question = TimeQuestion.None,
        choices = emptyList(),
    )
    return when (val t = time) {
        is TimeResolution.Resolved -> base.copy(
            date = t.at.toLocalDate(),
            time = t.at.toLocalTime().withSecond(0).withNano(0),
            anchor = t.anchor,
            exactAt = t.at.takeIf { t.anchor == TimeAnchor.FIXED_INSTANT },
        )
        is TimeResolution.Missing -> base.copy(date = t.date ?: today, question = TimeQuestion.MissingTime)
        is TimeResolution.AmbiguousMeridiem -> base.copy(
            date = t.pm.toLocalDate(),
            question = TimeQuestion.AmOrPm,
            choices = listOf(TimeChoice(t.am, TimeAnchor.WALL_CLOCK), TimeChoice(t.pm, TimeAnchor.WALL_CLOCK)),
        )
        is TimeResolution.InPast -> base.copy(
            date = t.requested.toLocalDate(),
            question = TimeQuestion.InPast(t.requested),
            choices = listOfNotNull(t.suggestion?.let { TimeChoice(it, TimeAnchor.WALL_CLOCK) }),
        )
        is TimeResolution.Multiple -> base.copy(
            date = t.options.firstOrNull()?.toLocalDate() ?: today,
            question = TimeQuestion.Several,
            choices = t.options.map { TimeChoice(it, TimeAnchor.WALL_CLOCK) },
        )
    }
}
