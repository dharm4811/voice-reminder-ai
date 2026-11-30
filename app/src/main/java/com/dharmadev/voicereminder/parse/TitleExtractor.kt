package com.dharmadev.voicereminder.parse

import java.util.Locale

/**
 * Builds the reminder title from whatever is left once time phrases are removed: strips the command wording
 * ("remind me to", "can you set a reminder for") and dangling connectors, keeping the user's own words, casing and
 * punctuation in between (e.g. "call Rahul", "pick up Mom's prescription").
 */
internal object TitleExtractor {

    private val TRIGGERS: List<List<String>> = listOf(
        "remind me", "set a reminder", "set reminder", "set an alarm", "set alarm", "create a reminder",
        "add a reminder", "make a reminder", "don't let me forget", "do not let me forget", "reminder",
    ).map { it.split(' ') }.sortedByDescending { it.size }

    /** Politeness words dropped only when they precede a trigger ("please remind me", "can you remind me"). */
    private val LEADING_FILLERS = setOf(
        "please", "hey", "hi", "ok", "okay", "so", "can", "could", "would", "will", "you", "kindly", "just", "and",
    )

    /** Words that only glue the trigger to the content ("remind me *to* …", "*about* …"). */
    private val LEADING_CONNECTORS = setOf("to", "that", "about", "of", "for", "called", "named", "saying", "or")

    private val TRAILING_DROPS = setOf("please", "at", "on", "by", "in", "and", "or", "to", "for", "around")

    private val NO_SPACE_BEFORE = setOf(",", ".", ";", ":", "!", "?")

    private val WHITESPACE = Regex("\\s+")

    private const val MAX_STACKED_TRIGGERS = 3

    fun extract(text: String, t: List<Token>, spans: List<Span>): String? {
        val covered = BooleanArray(t.size)
        spans.forEach { span -> for (k in span.start until span.end) covered[k] = true }
        var kept: List<Int> = t.indices.filter { !covered[it] }

        // Remove the command wording; repeat for stacked commands like "Reminder: remind me to …".
        repeat(MAX_STACKED_TRIGGERS) {
            val trigger = findTrigger(t, kept) ?: return@repeat
            val before = kept.subList(0, trigger.first)
            val after = kept.subList(trigger.last + 1, kept.size)
            kept = if (before.all { isFiller(t[it]) }) after else before + after
        }

        kept = kept.dropWhile { t[it].kind == TokenKind.PUNCT || t[it].norm in LEADING_CONNECTORS }
            .dropLastWhile { t[it].kind == TokenKind.PUNCT || t[it].norm in TRAILING_DROPS }
        if (kept.isEmpty()) return null

        val title = buildString {
            kept.forEachIndexed { n, k ->
                if (n > 0) {
                    val prev = kept[n - 1]
                    when {
                        k == prev + 1 -> append(text, t[prev].end, t[k].start)
                        t[k].text !in NO_SPACE_BEFORE -> append(' ')
                    }
                }
                append(t[k].text)
            }
        }.replace(WHITESPACE, " ").trim()

        return title.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    private fun isFiller(token: Token) = token.kind == TokenKind.PUNCT || token.norm in LEADING_FILLERS

    /** Positions (indices into [kept]) of the earliest trigger phrase, preferring the longest at that position. */
    private fun findTrigger(t: List<Token>, kept: List<Int>): IntRange? {
        for (p in kept.indices) {
            for (pattern in TRIGGERS) {
                if (p + pattern.size > kept.size) continue
                val matches = pattern.indices.all { n -> t[kept[p + n]].norm == pattern[n] }
                if (!matches) continue
                // A lone "reminder" is only a command at the start ("Reminder: call mom"), not in "pay the reminder fee".
                if (pattern.size == 1 && !kept.subList(0, p).all { isFiller(t[it]) }) continue
                return p until p + pattern.size
            }
        }
        return null
    }
}
