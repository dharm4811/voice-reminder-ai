package com.dharmadev.voicereminder.parse

import com.dharmadev.voicereminder.domain.TimeAnchor
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Deterministic, on-device parser for one English reminder sentence, e.g.
 * "Remind me at 8 PM to take my protein shake" or "In 30 minutes, remind me to switch off the washing machine".
 *
 * Pure Kotlin with an injected `now`, so it is fully unit-testable. It never guesses: missing, ambiguous, past or
 * conflicting times are reported as such for the review screen to resolve with the user.
 *
 * Interpretation rules worth knowing:
 * - "Friday" / "next Friday" mean the next Friday strictly after today; "this Friday" includes today.
 * - "midnight" means the end of the named day (tonight at midnight = 00:00 tomorrow).
 * - At night, 1–4 o'clock means early next morning ("tonight at 1" = 01:00 tomorrow).
 * - With no day named, each AM/PM option of an ambiguous time is the next occurrence of that time.
 * - When a day is named and only one AM/PM reading is still in the future, that reading is used
 *   (e.g. "today at 7" said at 10 AM means 7 PM); the review screen still shows it before saving.
 */
class ReminderParser {

    fun parse(transcript: String, now: ZonedDateTime): ParseResult {
        val text = transcript.trim()
        val tokens = Tokenizer.tokenize(text)
        val spans = TimeExpressions.find(tokens)
        return ParseResult(
            transcript = text,
            title = TitleExtractor.extract(text, tokens, spans),
            time = resolve(spans.map { it.expr }, now.withNano(0)),
        )
    }

    private data class Candidate(val hour: Int, val minute: Int, val dayShift: Long = 0)

    private fun resolve(exprs: List<Expr>, now: ZonedDateTime): TimeResolution {
        val today = now.toLocalDate()
        val relTimes = exprs.filterIsInstance<Expr.Relative>().map { now.plusSeconds(it.seconds) }.distinct()
        val clocks = exprs.filterIsInstance<Expr.Clock>().distinct()
        val dateExprs = exprs.filterIsInstance<Expr.DateExpr>()
        // Same calendar day named twice ("tonight … this evening") is not a conflict.
        val dates: List<Pair<Expr.DateExpr, LocalDate?>> =
            dateExprs.map { it to resolveDate(it, today) }.distinctBy { it.second }
        val part = exprs.filterIsInstance<Expr.Part>().firstOrNull()?.part
            ?: dateExprs.firstNotNullOfOrNull { it.part }

        if (dates.any { it.second == null }) return TimeResolution.Missing(null)

        if (clocks.isEmpty()) {
            return when {
                relTimes.isEmpty() -> TimeResolution.Missing(dates.singleOrNull()?.second)
                relTimes.size == 1 && dates.isEmpty() -> TimeResolution.Resolved(relTimes[0], TimeAnchor.FIXED_INSTANT)
                else -> TimeResolution.Multiple(relTimes.sorted())
            }
        }

        if (relTimes.isEmpty() && clocks.size == 1 && dates.size <= 1) {
            val (dateExpr, date) = dates.firstOrNull() ?: (null to null)
            return resolveSingle(dateExpr, date, clocks[0], part, now)
        }

        // Conflicting times: offer every reading, future only, earliest first.
        val dateChoices: List<Pair<Expr.DateExpr?, LocalDate?>> = dates.ifEmpty { listOf(null to null) }
        val clockOptions = dateChoices.flatMap { (_, date) ->
            clocks.flatMap { clock ->
                candidates(clock, part).map { c ->
                    if (date == null) rollForward(at(today, c, now), now) else at(date, c, now)
                }
            }
        }
        return TimeResolution.Multiple((relTimes + clockOptions).filter { it.isAfter(now) }.distinct().sorted())
    }

    private fun resolveSingle(
        dateExpr: Expr.DateExpr?,
        date: LocalDate?,
        clock: Expr.Clock,
        part: DayPart?,
        now: ZonedDateTime,
    ): TimeResolution {
        val today = now.toLocalDate()
        val options = candidates(clock, part)

        if (options.size == 2) {
            if (date == null) {
                val (am, pm) = options.map { rollForward(at(today, it, now), now) }
                return TimeResolution.AmbiguousMeridiem(am, pm)
            }
            val (am, pm) = options.map { at(date, it, now) }
            val future = listOf(am, pm).filter { it.isAfter(now) }
            return when (future.size) {
                2 -> TimeResolution.AmbiguousMeridiem(am, pm)
                1 -> TimeResolution.Resolved(future[0], TimeAnchor.WALL_CLOCK)
                else -> TimeResolution.InPast(pm, suggestion(dateExpr, pm, now))
            }
        }

        val target = at(date ?: today, options[0], now)
        return if (target.isAfter(now)) {
            TimeResolution.Resolved(target, TimeAnchor.WALL_CLOCK)
        } else {
            TimeResolution.InPast(target, suggestion(dateExpr, target, now))
        }
    }

    /** One reading if the hour is clear from AM/PM, 24-hour form or part of day; otherwise the AM and PM readings. */
    private fun candidates(clock: Expr.Clock, part: DayPart?): List<Candidate> {
        if (clock.midnight) return listOf(Candidate(0, 0, dayShift = 1))
        if (clock.meridiem != null || clock.unambiguous) return listOf(Candidate(clock.hour, clock.minute))
        val h = clock.hour
        val m = clock.minute
        if (part != null) {
            return listOf(
                when (part) {
                    DayPart.MORNING -> Candidate(if (h == 12) 0 else h, m)
                    DayPart.AFTERNOON -> Candidate(if (h == 12) 12 else h + 12, m)
                    DayPart.EVENING -> if (h == 12) Candidate(0, m, 1) else Candidate(h + 12, m)
                    DayPart.NIGHT -> when (h) {
                        in 5..11 -> Candidate(h + 12, m)
                        12 -> Candidate(0, m, 1)
                        else -> Candidate(h, m, 1) // 1–4 at night: early next morning
                    }
                },
            )
        }
        return listOf(Candidate(h % 12, m), Candidate(h % 12 + 12, m))
    }

    private fun at(date: LocalDate, c: Candidate, now: ZonedDateTime): ZonedDateTime =
        ZonedDateTime.of(date.plusDays(c.dayShift), LocalTime.of(c.hour, c.minute), now.zone)

    private fun rollForward(at: ZonedDateTime, now: ZonedDateTime): ZonedDateTime =
        if (at.isAfter(now)) at else ZonedDateTime.of(at.toLocalDate().plusDays(1), at.toLocalTime(), at.zone)

    /** What the user probably meant when a time has passed: tomorrow for today/no day, next week for a weekday. */
    private fun suggestion(dateExpr: Expr.DateExpr?, requested: ZonedDateTime, now: ZonedDateTime): ZonedDateTime? {
        val days = when {
            dateExpr == null -> 1L
            dateExpr is Expr.DayOffset && dateExpr.days == 0 -> 1L
            dateExpr is Expr.Weekday -> 7L
            else -> return null
        }
        val next = ZonedDateTime.of(requested.toLocalDate().plusDays(days), requested.toLocalTime(), requested.zone)
        return next.takeIf { it.isAfter(now) }
    }

    private fun resolveDate(expr: Expr.DateExpr, today: LocalDate): LocalDate? = when (expr) {
        is Expr.DayOffset -> today.plusDays(expr.days.toLong())
        is Expr.Weekday -> today.with(
            if (expr.includeToday) TemporalAdjusters.nextOrSame(expr.day) else TemporalAdjusters.next(expr.day),
        )
        is Expr.MonthDay -> if (expr.year != null) {
            runCatching { LocalDate.of(expr.year, expr.month, expr.day) }.getOrNull()
        } else {
            // Next occurrence on or after today; loops past non-leap years for 29 February.
            (today.year..today.year + 8).firstNotNullOfOrNull { year ->
                runCatching { LocalDate.of(year, expr.month, expr.day) }.getOrNull()?.takeIf { !it.isBefore(today) }
            }
        }
    }
}
