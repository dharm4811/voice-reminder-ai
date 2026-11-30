package com.dharmadev.voicereminder.parse

/** Reads small cardinal and ordinal numbers written as digits or English words ("twenty-five", "5th", "third"). */
internal object NumberWords {

    private val ONES = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ).withIndex().associate { (i, w) -> w to i }

    private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50)

    private val ORDINAL_ONES = listOf(
        "zeroth", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
        "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth",
        "nineteenth",
    ).withIndex().associate { (i, w) -> w to i }

    private val ORDINAL_TENS = mapOf("twentieth" to 20, "thirtieth" to 30)

    private val ORDINAL_SUFFIXES = setOf("st", "nd", "rd", "th")

    /** A number read from [length] tokens. */
    data class Read(val value: Int, val length: Int)

    /** Cardinal at [i]: digits, "seven", "twenty five", "twenty-five". */
    fun cardinal(t: List<Token>, i: Int): Read? {
        val tok = t.getOrNull(i) ?: return null
        if (tok.kind == TokenKind.NUMBER) return tok.text.toIntOrNull()?.let { Read(it, 1) }
        ONES[tok.norm]?.let { return Read(it, 1) }
        val tens = TENS[tok.norm] ?: return null
        // "twenty five" or "twenty-five"
        val unitAt = if (t.getOrNull(i + 1)?.text == "-") i + 2 else i + 1
        val unit = t.getOrNull(unitAt)?.norm?.let { ONES[it] }
        return if (unit != null && unit in 1..9) Read(tens + unit, unitAt - i + 1) else Read(tens, 1)
    }

    /** Ordinal at [i]: "5th", "5 th", "fifth", "twenty-first", or a bare day number ("5"). */
    fun ordinal(t: List<Token>, i: Int): Read? {
        val tok = t.getOrNull(i) ?: return null
        if (tok.kind == TokenKind.NUMBER) {
            val value = tok.text.toIntOrNull() ?: return null
            val next = t.getOrNull(i + 1)
            val suffixed = next != null && next.start == tok.end && next.norm in ORDINAL_SUFFIXES
            return Read(value, if (suffixed) 2 else 1)
        }
        ORDINAL_ONES[tok.norm]?.let { return Read(it, 1) }
        ORDINAL_TENS[tok.norm]?.let { return Read(it, 1) }
        val tens = TENS[tok.norm] ?: return null
        val unitAt = if (t.getOrNull(i + 1)?.text == "-") i + 2 else i + 1
        val unit = t.getOrNull(unitAt)?.norm?.let { ORDINAL_ONES[it] } ?: return null
        return if (unit in 1..9) Read(tens + unit, unitAt - i + 1) else null
    }
}
