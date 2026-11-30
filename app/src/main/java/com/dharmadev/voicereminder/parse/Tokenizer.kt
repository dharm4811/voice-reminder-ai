package com.dharmadev.voicereminder.parse

import java.util.Locale

internal enum class TokenKind { WORD, NUMBER, CLOCK, PUNCT }

/** A token with its character offsets in the original sentence, so the title can be rebuilt verbatim. */
internal data class Token(val text: String, val start: Int, val end: Int, val kind: TokenKind) {
    /** Lower-cased, curly apostrophes straightened. Used for matching only, never for the title. */
    val norm: String = text.lowercase(Locale.ROOT).replace('’', '\'')
}

internal object Tokenizer {

    // Order matters: clock ("8:30", "7.45") before plain numbers; letters include combining marks (\p{M}) so that
    // Devanagari words stay whole when Hindi support arrives.
    private val PATTERN = Regex(
        """(\d{1,2}[:.]\d{2})(?!\d)""" +
            """|(\d+)""" +
            """|([\p{L}\p{M}]+(?:['’][\p{L}\p{M}]+)*)""" +
            """|(\S)""",
    )

    fun tokenize(text: String): List<Token> = PATTERN.findAll(text).map { m ->
        val kind = when {
            m.groups[1] != null -> TokenKind.CLOCK
            m.groups[2] != null -> TokenKind.NUMBER
            m.groups[3] != null -> TokenKind.WORD
            else -> TokenKind.PUNCT
        }
        Token(m.value, m.range.first, m.range.last + 1, kind)
    }.toList()
}
