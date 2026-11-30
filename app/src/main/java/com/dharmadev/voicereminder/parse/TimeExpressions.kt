package com.dharmadev.voicereminder.parse

import java.time.DayOfWeek

internal enum class DayPart { MORNING, AFTERNOON, EVENING, NIGHT }

internal enum class Meridiem { AM, PM }

/** A recognised time-related phrase. */
internal sealed interface Expr {

    /** "in 30 minutes", "an hour from now". */
    data class Relative(val seconds: Long) : Expr

    sealed interface DateExpr : Expr {
        val part: DayPart?
    }

    /** "today" (0), "tomorrow" (1), "in 3 days". */
    data class DayOffset(val days: Int, override val part: DayPart? = null) : DateExpr

    /** "friday" / "next friday" (strictly after today); "this friday" (today if it is Friday). */
    data class Weekday(val day: DayOfWeek, val includeToday: Boolean, override val part: DayPart? = null) : DateExpr

    /** "5 December", "December 5th 2027". Year null means the next such date. */
    data class MonthDay(val month: Int, val day: Int, val year: Int?, override val part: DayPart? = null) : DateExpr

    /** "in the morning", "at night". */
    data class Part(val part: DayPart) : Expr

    /**
     * A clock time. [unambiguous] is true when the hour can only mean one thing (24-hour form, noon, midnight);
     * otherwise, without [meridiem], an hour 1..12 needs AM/PM context.
     */
    data class Clock(
        val hour: Int,
        val minute: Int,
        val meridiem: Meridiem?,
        val unambiguous: Boolean,
        val midnight: Boolean = false,
    ) : Expr
}

/** Tokens [start, end) form [expr]. */
internal data class Span(val start: Int, val end: Int, val expr: Expr)

/**
 * Finds time phrases in a token list. Each matcher is anchored at one token position; at every position the longest
 * match wins and scanning resumes after it, so phrases never overlap.
 *
 * Deliberately conservative: a bare number only counts as a time with a preposition ("at 7") or AM/PM/o'clock,
 * and part-of-day words only count in phrases like "in the morning" or "tomorrow evening", so titles such as
 * "buy 2 apples" or "morning walk" are left alone.
 */
internal object TimeExpressions {

    fun find(t: List<Token>): List<Span> {
        val spans = mutableListOf<Span>()
        var i = 0
        while (i < t.size) {
            val best = listOfNotNull(relative(t, i), date(t, i), part(t, i), clock(t, i))
                .maxByOrNull { it.end - it.start }
            if (best != null) {
                spans += best
                i = best.end
            } else {
                i++
            }
        }
        return spans
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private fun List<Token>.norm(i: Int): String? = getOrNull(i)?.norm

    private val DAY_PARTS = mapOf(
        "morning" to DayPart.MORNING,
        "afternoon" to DayPart.AFTERNOON,
        "evening" to DayPart.EVENING,
        "night" to DayPart.NIGHT,
    )

    private val WEEKDAYS = DayOfWeek.entries.associateBy { it.name.lowercase() }

    private val MONTHS: Map<String, Int> = buildMap {
        listOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december",
        ).forEachIndexed { i, name -> put(name, i + 1) }
        putAll(
            mapOf(
                "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "jun" to 6, "jul" to 7,
                "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
            ),
        )
    }

    private val CLOCK_PREPOSITIONS = setOf("at", "by", "around", "@")

    private val WORD_HOUR_FOLLOWERS = setOf(
        "today", "tonight", "tomorrow", "this", "next", "in", "on", "and", "to", "remind", "please",
    )

    // ---- relative durations ----------------------------------------------------------------------------------------

    private data class Duration(val seconds: Long, val days: Int?, val end: Int)

    private fun relative(t: List<Token>, i: Int): Span? {
        val lead = t.norm(i) == "in" || t.norm(i) == "after"
        val d = duration(t, if (lead) i + 1 else i) ?: return null
        var end = d.end
        val trailing = when {
            t.norm(end) == "from" && t.norm(end + 1) == "now" -> 2
            t.norm(end) == "later" -> 1
            else -> 0
        }
        if (!lead && trailing == 0) return null
        end += trailing
        val expr = if (d.days != null) Expr.DayOffset(d.days) else Expr.Relative(d.seconds)
        return Span(i, end, expr)
    }

    private fun duration(t: List<Token>, i: Int): Duration? {
        val first = amountAndUnit(t, i) ?: return null
        var seconds = first.seconds
        var end = first.end
        val isDays = first.isDayUnit
        if (t.norm(end) == "and") {
            if (t.norm(end + 1) == "a" && t.norm(end + 2) == "half") {
                // "an hour and a half": half of the last unit
                seconds += first.unitSeconds / 2
                end += 3
            } else {
                val more = amountAndUnit(t, end + 1)
                if (more != null && more.isDayUnit == isDays) {
                    seconds += more.seconds
                    end = more.end
                }
            }
        }
        if (isDays) {
            if (seconds % DAY_SECONDS != 0L) return null
            return Duration(seconds, (seconds / DAY_SECONDS).toInt(), end)
        }
        if (seconds <= 0) return null
        return Duration(seconds, null, end)
    }

    private data class AmountUnit(val seconds: Long, val end: Int, val isDayUnit: Boolean, val unitSeconds: Long)

    /** Reads e.g. "30 minutes", "half an hour", "two and a half hours". */
    private fun amountAndUnit(t: List<Token>, i: Int): AmountUnit? {
        var j = i
        val amount: Double
        when {
            t.norm(j) == "half" && (t.norm(j + 1) == "a" || t.norm(j + 1) == "an") -> { amount = 0.5; j += 2 }
            (t.norm(j) == "a" && t.norm(j + 1) == "quarter" && t.norm(j + 2) == "of" &&
                (t.norm(j + 3) == "a" || t.norm(j + 3) == "an")) -> { amount = 0.25; j += 4 }
            t.norm(j) == "quarter" && t.norm(j + 1) == "of" && (t.norm(j + 2) == "a" || t.norm(j + 2) == "an") -> {
                amount = 0.25; j += 3
            }
            t.norm(j) == "a" || t.norm(j) == "an" -> { amount = 1.0; j += 1 }
            else -> {
                val n = NumberWords.cardinal(t, j) ?: return null
                j += n.length
                if (t.norm(j) == "and" && t.norm(j + 1) == "a" && t.norm(j + 2) == "half") {
                    amount = n.value + 0.5; j += 3
                } else {
                    amount = n.value.toDouble()
                }
            }
        }
        // "5-min", "10-minute" as some recognisers write it.
        if (t.getOrNull(j)?.text == "-" && unit(t.norm(j + 1)) != null) j++
        val (unitSeconds, isDay) = unit(t.norm(j)) ?: return null
        return AmountUnit((amount * unitSeconds).toLong(), j + 1, isDay, unitSeconds)
    }

    private fun unit(word: String?): Pair<Long, Boolean>? = when (word) {
        "second", "seconds", "sec", "secs" -> 1L to false
        "minute", "minutes", "min", "mins" -> 60L to false
        "hour", "hours", "hr", "hrs" -> 3_600L to false
        "day", "days" -> DAY_SECONDS to true
        "week", "weeks" -> 7 * DAY_SECONDS to true
        else -> null
    }

    private const val DAY_SECONDS = 86_400L

    // ---- dates ----------------------------------------------------------------------------------------------------

    private fun date(t: List<Token>, i: Int): Span? {
        val j = if (t.norm(i) == "on" || t.norm(i) == "by") i + 1 else i
        val base: Pair<Expr.DateExpr, Int> = baseDate(t, j) ?: return null
        var (expr, end) = base
        // "tomorrow morning", "friday evening"
        val trailingPart = DAY_PARTS[t.norm(end)]
        if (trailingPart != null && expr.part == null) {
            expr = when (expr) {
                is Expr.DayOffset -> expr.copy(part = trailingPart)
                is Expr.Weekday -> expr.copy(part = trailingPart)
                is Expr.MonthDay -> expr.copy(part = trailingPart)
            }
            end++
        }
        return Span(i, end, expr)
    }

    private fun baseDate(t: List<Token>, j: Int): Pair<Expr.DateExpr, Int>? {
        val w = t.norm(j) ?: return null
        when (w) {
            "today" -> return Expr.DayOffset(0) to j + 1
            "tonight" -> return Expr.DayOffset(0, DayPart.NIGHT) to j + 1
            "tomorrow", "tmrw", "tomorrow's" -> return Expr.DayOffset(1) to j + 1
            "this" -> {
                DAY_PARTS[t.norm(j + 1)]?.let { return Expr.DayOffset(0, it) to j + 2 }
                WEEKDAYS[t.norm(j + 1)]?.let { return Expr.Weekday(it, includeToday = true) to j + 2 }
                return null
            }
            "next" -> {
                WEEKDAYS[t.norm(j + 1)]?.let { return Expr.Weekday(it, includeToday = false) to j + 2 }
                return null
            }
        }
        // "(the) day after tomorrow"
        val d = if (w == "the") j + 1 else j
        if (t.norm(d) == "day" && t.norm(d + 1) == "after" && t.norm(d + 2) == "tomorrow") {
            return Expr.DayOffset(2) to d + 3
        }
        WEEKDAYS[w]?.let { return Expr.Weekday(it, includeToday = false) to j + 1 }
        return monthDay(t, j)
    }

    private fun monthDay(t: List<Token>, j: Int): Pair<Expr.DateExpr, Int>? {
        // "(the) 5th (of) December" | "December (the) 5th"
        var k = if (t.norm(j) == "the") j + 1 else j
        NumberWords.ordinal(t, k)?.let { day ->
            k += day.length
            if (t.norm(k) == "of") k++
            val month = MONTHS[t.norm(k)] ?: return null
            return withYear(t, month, day.value, k + 1)
        }
        val month = MONTHS[t.norm(j)] ?: return null
        k = j + 1
        if (t.norm(k) == "the") k++
        val day = NumberWords.ordinal(t, k) ?: return null
        return withYear(t, month, day.value, k + day.length)
    }

    private fun withYear(t: List<Token>, month: Int, day: Int, end: Int): Pair<Expr.DateExpr, Int>? {
        // Validate against a leap year so 29 February is accepted; the resolver picks a real year.
        if (day !in 1..java.time.Month.of(month).maxLength()) return null
        var k = end
        if (t.getOrNull(k)?.text == ",") k++
        val yearTok = t.getOrNull(k)
        val year = yearTok?.takeIf { it.kind == TokenKind.NUMBER && it.text.length == 4 }?.text?.toIntOrNull()
        return if (year != null && year in 2000..2100) {
            Expr.MonthDay(month, day, year) to k + 1
        } else {
            Expr.MonthDay(month, day, null) to end
        }
    }

    // ---- parts of day ---------------------------------------------------------------------------------------------

    private fun part(t: List<Token>, i: Int): Span? {
        if (t.norm(i) == "in" && t.norm(i + 1) == "the") {
            DAY_PARTS[t.norm(i + 2)]?.let { return Span(i, i + 3, Expr.Part(it)) }
        }
        if (t.norm(i) == "at" && t.norm(i + 1) == "night") return Span(i, i + 2, Expr.Part(DayPart.NIGHT))
        return null
    }

    // ---- clock times ----------------------------------------------------------------------------------------------

    private fun clock(t: List<Token>, i: Int): Span? {
        var j = i
        val hasPrep = t.norm(j) in CLOCK_PREPOSITIONS
        if (hasPrep) j++
        if (hasPrep && (t.norm(j) == "about" || t.norm(j) == "around")) j++

        special(t, j)?.let { (expr, end) -> return Span(i, end, expr) }
        fraction(t, j, hasPrep)?.let { (expr, end) -> return withMeridiem(t, expr, end, i) }
        hourMinute(t, j, hasPrep)?.let { (expr, end) -> return Span(i, end, expr) }
        return null
    }

    /** Applies a trailing AM/PM to a fraction-style clock ("quarter to 9 pm"). */
    private fun withMeridiem(t: List<Token>, expr: Expr.Clock, end: Int, start: Int): Span {
        val m = meridiem(t, end) ?: return Span(start, end, expr)
        return Span(start, m.second, applyMeridiem(expr.hour, expr.minute, m.first, expr.unambiguous))
    }

    /** "noon", "midday", "midnight", optionally preceded by "12". */
    private fun special(t: List<Token>, j: Int): Pair<Expr.Clock, Int>? {
        val k = if (t.getOrNull(j)?.text == "12") j + 1 else j
        return when (t.norm(k)) {
            "noon", "midday" -> Expr.Clock(12, 0, Meridiem.PM, unambiguous = true) to k + 1
            "midnight" -> Expr.Clock(0, 0, Meridiem.AM, unambiguous = true, midnight = true) to k + 1
            else -> null
        }
    }

    /** "half past 7", "quarter to 9", "ten past eight" (the last needs a preposition). */
    private fun fraction(t: List<Token>, j: Int, hasPrep: Boolean): Pair<Expr.Clock, Int>? {
        var k = j
        if (t.norm(k) == "a" && t.norm(k + 1) == "quarter") k++
        val minutes: Int = when (t.norm(k)) {
            "half" -> 30.also { k++ }
            "quarter" -> 15.also { k++ }
            else -> {
                if (!hasPrep) return null
                val n = NumberWords.cardinal(t, k) ?: return null
                if (n.value !in 1..59) return null
                k += n.length
                if (t.norm(k) == "minutes" || t.norm(k) == "minute" || t.norm(k) == "mins") k++
                n.value
            }
        }
        val before = when (t.norm(k)) {
            "past", "after" -> false
            "to", "before", "till" -> true
            else -> return null
        }
        if (minutes == 30 && before) return null
        val hour = NumberWords.cardinal(t, k + 1) ?: return null
        if (hour.value !in 1..23) return null
        var end = k + 1 + hour.length
        end = skipOClock(t, end)
        val total = Math.floorMod(hour.value * 60 + if (before) -minutes else minutes, 24 * 60)
        val h = total / 60
        val clockHour = if (h == 0 && hour.value in 1..12) 12 else h
        return Expr.Clock(clockHour, total % 60, null, unambiguous = hour.value > 12) to end
    }

    /** "7", "7:30", "seven thirty", "8 oh 5", followed by optional AM/PM or o'clock. */
    private fun hourMinute(t: List<Token>, j: Int, hasPrep: Boolean): Pair<Expr.Clock, Int>? {
        val tok = t.getOrNull(j) ?: return null
        var hour: Int
        var minute = 0
        var end: Int
        var unambiguous = false
        val colonForm = tok.kind == TokenKind.CLOCK && tok.text.contains(':')

        if (tok.kind == TokenKind.CLOCK) {
            val (h, m) = tok.text.split(':', '.').map { it.toInt() }
            hour = h
            minute = m
            end = j + 1
            unambiguous = tok.text.startsWith("0") || h == 0 || h > 12
        } else {
            val h = NumberWords.cardinal(t, j) ?: return null
            hour = h.value
            end = j + h.length
            unambiguous = hour == 0 || hour > 12
            val next = t.getOrNull(end)
            if (tok.kind == TokenKind.WORD) {
                // "seven thirty", "eight oh five"
                if (next?.norm == "oh" || next?.norm == "o") {
                    NumberWords.cardinal(t, end + 1)?.takeIf { it.value in 1..9 }?.let {
                        minute = it.value
                        end += 1 + it.length
                    }
                } else {
                    NumberWords.cardinal(t, end)?.takeIf { it.value in 10..59 && next?.kind == TokenKind.WORD }?.let {
                        minute = it.value
                        end += it.length
                    }
                }
            } else if (next?.kind == TokenKind.NUMBER && next.text.length == 2 && meridiem(t, end + 1) != null) {
                // "7 30 pm" as some recognisers emit it
                minute = next.text.toInt()
                end++
            }
        }
        if (hour !in 0..23 || minute !in 0..59) return null

        val meridiem = meridiem(t, end)
        val oClockEnd = skipOClock(t, end)
        val hasOClock = oClockEnd != end
        if (!hasPrep && !colonForm && meridiem == null && !hasOClock) return null
        if (tok.kind == TokenKind.CLOCK && !colonForm && !hasPrep && meridiem == null) return null
        // "look at one thing": a bare spelled-out number after "at" is only a time if what follows fits a time.
        if (tok.kind == TokenKind.WORD && meridiem == null && !hasOClock && end == j + 1) {
            val follower = t.getOrNull(end)
            if (follower?.kind == TokenKind.WORD && follower.norm !in WORD_HOUR_FOLLOWERS) return null
        }

        if (meridiem != null) {
            return applyMeridiem(hour, minute, meridiem.first, unambiguous) to meridiem.second
        }
        return Expr.Clock(hour, minute, null, unambiguous) to oClockEnd
    }

    private fun applyMeridiem(hour: Int, minute: Int, meridiem: Meridiem, unambiguous: Boolean): Expr.Clock {
        // "13 pm" / "0 am": the 24-hour value wins and the AM/PM word is ignored.
        if (hour !in 1..12) return Expr.Clock(hour, minute, null, unambiguous = true)
        val h24 = when (meridiem) {
            Meridiem.AM -> if (hour == 12) 0 else hour
            Meridiem.PM -> if (hour == 12) 12 else hour + 12
        }
        return Expr.Clock(h24, minute, meridiem, unambiguous = true)
    }

    private fun skipOClock(t: List<Token>, k: Int): Int = when {
        t.norm(k) == "o'clock" || t.norm(k) == "oclock" -> k + 1
        t.norm(k) == "o" && t.norm(k + 1) == "clock" -> k + 2
        else -> k
    }

    /** "am", "pm", "a.m.", "p. m.", "a m". Returns the meridiem and the index after it. */
    private fun meridiem(t: List<Token>, k: Int): Pair<Meridiem, Int>? {
        val w = t.norm(k) ?: return null
        val m = when (w) {
            "am", "a" -> Meridiem.AM
            "pm", "p" -> Meridiem.PM
            else -> return null
        }
        var end = k + 1
        if (w.length == 1) {
            if (t.getOrNull(end)?.text == ".") end++
            if (t.norm(end) != "m") return null
            end++
        }
        // Swallow a trailing dot only when it is glued to the letters ("p.m."), not a sentence end after a space.
        val dot = t.getOrNull(end)
        if (dot?.text == "." && dot.start == t[end - 1].end && w.length == 1) end++
        return m to end
    }
}
